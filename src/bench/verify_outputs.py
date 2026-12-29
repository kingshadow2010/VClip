"""Read-only checks for the isolated MatchedTrial instance. Requires local FFmpeg and FFprobe."""
import argparse
import json
import re
import subprocess
from pathlib import Path


def run(*cmd):
    return subprocess.check_output(cmd, stdin=subprocess.DEVNULL, timeout=240, text=True).strip()


def video(path, ffmpeg, ffprobe):
    streams = json.loads(run(ffprobe, "-v", "error", "-show_entries",
                             "stream=codec_type,codec_name,width,height,duration,nb_frames",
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
    flags = run(ffprobe, "-v", "error", "-select_streams", "v:0", "-show_entries",
                "packet=flags", "-of", "default=nokey=1:noprint_wrappers=1", path).splitlines()
    if len(flags) != count:
        raise ValueError(f"Packet count differs from MP4 sample count for {path}")
    visible = sum("D" not in flag for flag in flags)
    progress = run(ffmpeg, "-v", "error", "-nostdin", "-xerror", "-threads", "1", "-i", path,
                   "-map", "0:v:0", "-map", "0:a?", "-fps_mode", "passthrough",
                   "-progress", "pipe:1", "-nostats", "-f", "null", "-")
    frames = re.findall(r"^frame=\s*(\d+)$", progress, re.M)
    if not visible or not frames or int(frames[-1]) != visible or "progress=end" not in progress:
        raise ValueError(f"Decoded count differs from visible MP4 sample count for {path}")
    print(f"{path.name}  {v['width']}x{v['height']}  {visible}/{count} visible/stored frames  {duration:.6f}s  "
          f"{visible / duration:.2f} fps  {len(streams)-1} other streams", flush=True)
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
    seconds = [video(base / "clips" / name, args.ffmpeg, args.ffprobe) for name in clips]
    if not 29 <= seconds[1] <= 30.1:
        raise ValueError(f"Expected a full replay, got {seconds[1]} seconds")
    if not args.capture_only:
        movies = re.findall(r"TRIAL_OUTPUT [^\n]*?(MatchedTrial(?: \(\d+\))?\.mp4)", log)
        if len(set(movies)) != 2:
            raise ValueError(f"Expected two movie exports, got {movies}")
        for name in movies:
            video(exports / name, args.ffmpeg, args.ffprobe)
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
