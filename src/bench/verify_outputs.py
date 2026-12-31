"""Read-only checks for the isolated MatchedTrial instance. Requires local FFmpeg and FFprobe."""
import argparse
import json
import re
import subprocess
from fractions import Fraction
from pathlib import Path


def run(*cmd):
    return subprocess.check_output(cmd, stdin=subprocess.DEVNULL, timeout=240, text=True).strip()


def cadence(stream, packets, *, fps=30, constant=False):
    """Measure presentation holds in a matched trial, independent of decode order."""
    if len(packets) != int(stream["nb_frames"]):
        raise ValueError("Packet count differs from MP4 sample count")
    # One timestamp step per requested picture. Use the trial target, not
    # avg_frame_rate, which is already biased by missed presentations.
    step = 1 / (Fraction(stream["time_base"]) * fps)
    if step.denominator != 1 or step < 1:
        raise ValueError(f"Time base cannot represent the trial target of {fps} FPS exactly")
    ticks = int(step)
    start = int(stream["start_pts"])
    end = start + int(stream["duration_ts"])
    if start != 0:
        raise ValueError(f"Unexpected first video timestamp {start}")
    # The edit list can hide pre-roll. B frames can put PTS out of packet order.
    pts = sorted(int(p["pts"]) for p in packets if "D" not in p["flags"])
    if not pts or pts[0] != start:
        raise ValueError("Missing first visible presentation")
    spans = [b - a for a, b in zip(pts, pts[1:] + [end])]
    if any(delta <= 0 or delta % ticks for delta in spans):
        raise ValueError("Duplicate, out-of-range or off-grid presentation timestamp")
    if constant and any(delta != ticks for delta in spans):
        raise ValueError("Missed presentation in a constant-rate movie export")
    longest_start = pts[spans.index(max(spans))] - start
    spans.sort()
    count = len(spans)
    return {
        "count": count,
        "held_slots": (end - start) // ticks - count,
        "long_holds": sum(10 * delta >= ticks * fps for delta in spans),
        "p99_ms": spans[(99 * count - 1) // 100] * 1000 / (ticks * fps),
        "max_start_ms": longest_start * 1000 / (ticks * fps),
        "max_ms": spans[-1] * 1000 / (ticks * fps),
    }


def capture_rate(log):
    """Older trials always captured at 30. Reject mixed logs instead of guessing from the video."""
    targets = {int(row[8]) for line in log.splitlines()
               if line.startswith("CAPTURE_WINDOW ") and len(row := line.split()) >= 9}
    if not targets:
        return 30
    if len(targets) != 1 or not targets <= {30, 60}:
        raise ValueError(f"Inconsistent or unsupported trial FPS: {sorted(targets)}")
    return targets.pop()


def video(path, ffmpeg, ffprobe, fps):
    streams = json.loads(run(ffprobe, "-v", "error", "-show_entries",
                             "stream=codec_type,codec_name,width,height,duration,nb_frames,time_base,start_pts,duration_ts",
                             "-of", "json", path))["streams"]
    pictures = [s for s in streams if s["codec_type"] == "video"]
    if len(pictures) != 1:
        raise ValueError(f"Expected one video stream in {path}")
    v = pictures[0]
    count = int(v["nb_frames"])
    duration = float(v["duration"])
    if duration <= 0 or count <= 0 or v["codec_name"] != "h264" or min(v["width"], v["height"]) <= 0:
        raise ValueError(f"Invalid H.264 output for {path}: {v}")
    if path.parent.name == "clips" and (v["width"], v["height"]) != (1280, 720):
        raise ValueError(f"Expected 720p capture in {path}")
    # A stream-copy replay can begin between keyframes. MP4 keeps the decoding
    # lead-in and flags it for discard. Players do not display those frames.
    packets = json.loads(run(ffprobe, "-v", "error", "-select_streams", "v:0", "-show_entries",
                             "packet=pts,flags", "-of", "json", path))["packets"]
    try:
        timing = cadence(v, packets, fps=fps, constant=path.parent.name == "exports")
    except (ValueError, KeyError, ZeroDivisionError) as exc:
        raise ValueError(f"Bad frame timing for {path}: {exc}") from exc
    visible = timing["count"]
    progress = run(ffmpeg, "-v", "error", "-nostdin", "-xerror", "-threads", "1", "-i", path,
                   "-map", "0:v:0", "-map", "0:a?", "-fps_mode", "passthrough",
                   "-progress", "pipe:1", "-nostats", "-f", "null", "-")
    frames = re.findall(r"^frame=\s*(\d+)$", progress, re.M)
    if not visible or not frames or int(frames[-1]) != visible or "progress=end" not in progress:
        raise ValueError(f"Decoded count differs from visible MP4 sample count for {path}")
    print(f"{path.name}  {v['width']}x{v['height']}  {visible}/{count} visible/stored frames  {duration:.6f}s  "
          f"{visible / duration:.2f} fps  {len(streams)-1} other streams", flush=True)
    print(f"  {timing['held_slots']} held slots, {timing['long_holds']} presentations >=100 ms, "
          f"p99 / max {timing['p99_ms']:.2f} / {timing['max_ms']:.2f} ms", flush=True)
    if timing["held_slots"]:
        begin = timing["max_start_ms"]
        print(f"  first longest hold {begin/1000:.3f} to {(begin+timing['max_ms'])/1000:.3f} s", flush=True)
    return duration


def pixel_hash(path, ffmpeg, rotate=False):
    return run(ffmpeg, "-v", "error", "-nostdin", "-xerror", "-threads", "1", "-i", path,
               "-filter_threads", "1", "-vf", "transpose=clock,format=rgb24" if rotate else "format=rgb24",
               "-frames:v", "1", "-f", "hash", "-hash", "sha256", "-")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("log", type=Path)
    parser.add_argument("--instance", type=Path, default=Path("run/bench"))
    parser.add_argument("--ffmpeg", default="ffmpeg")
    parser.add_argument("--ffprobe", default="ffprobe")
    parser.add_argument("--capture-only", action="store_true", help="Skip the two movie exports")
    parser.add_argument("--skip-photo", action="store_true", help="For runs before the photo trial")
    args = parser.parse_args()
    log = args.log.read_text(encoding="utf-8", errors="replace")
    base = args.instance
    exports = base / "vclip" / "exports"
    clips = sorted(set(re.findall(r"(?:Recording saved|Clip saved)[^:\n]*?(VClip-[0-9-]+\.mp4)", log)))
    if len(clips) != 3:
        raise ValueError(f"Expected three distinct recordings, got {clips}")
    fps = capture_rate(log)
    seconds = [video(base / "clips" / name, args.ffmpeg, args.ffprobe, fps) for name in clips]
    if not 29 <= seconds[1] <= 30.1:
        raise ValueError(f"Expected a full replay, got {seconds[1]} seconds")
    if not args.capture_only:
        movies = re.findall(r"TRIAL_OUTPUT [^\n]*?(MatchedTrial(?: \(\d+\))?\.mp4)", log)
        if len(set(movies)) != 2:
            raise ValueError(f"Expected two movie exports, got {movies}")
        for name in movies:
            video(exports / name, args.ffmpeg, args.ffprobe, fps)
    if not args.skip_photo:
        source = re.search(r"TRIAL_BIND Screenshot saved .*?(VClip-[0-9-]+\.png)", log)
        copy = re.search(r"TRIAL_PHOTO .*?(VClip-[0-9-]+-edit(?: \(\d+\))?\.png)", log)
        if not source or not copy:
            raise ValueError("Missing capture or photo export")
        expected = pixel_hash(base / "screenshots" / "vclip" / source[1], args.ffmpeg, True)
        actual = pixel_hash(exports / copy[1], args.ffmpeg)
        if not expected.startswith("SHA256=") or expected != actual:
            raise ValueError(f"Rotated RGB mismatch: {expected} != {actual}")
        print(f"{copy[1]}  clockwise RGB matches  {actual}")


if __name__ == "__main__":
    main()
