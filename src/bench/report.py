"""Join Minecraft frame, encoder and Java process measurements with Windows samples."""
from pathlib import Path
from statistics import median
import collections
import sys

def fmt(values, fn=median):
    return round(fn(values), 1) if values else "n/a"

def summarize(gpu, paths):
    samples = collections.defaultdict(list)
    for line in gpu.read_text().splitlines():
        row = line.split()
        if len(row) == 4:
            timestamp, pid, engine, mib = map(float, row)
            samples[pid].append((timestamp, engine, mib))
    print("| Scenario | Frames | Median FPS | 1% low | Frame ms p50 / p95 / p99 / max | Java CPU % | System CPU % | GPU engine % | Heap MiB median / peak | Working set MiB median / peak |")
    print("|---|" + "---:|" * 9)
    for name in paths:
        loads = collections.defaultdict(list)
        times = {}
        for line in name.read_text(encoding="utf-8", errors="replace").splitlines():
            if line.startswith("LOAD "):
                _, mode, *data = line.split()
                loads[mode].append(tuple(map(float, data)))
            if line.startswith("TIMES "):
                _, mode, *data = line.split()
                times[mode] = " / ".join(data)
            if not line.startswith("TRIAL "):
                continue
            _, mode, n, fps, low = line.split()
            rows = loads.pop(mode, [])
            if not rows or mode in ("switch", "screens", "warm"):
                continue
            first, pid, *_ = rows[0]
            group = [s for s in samples[pid] if first-450 <= s[0] <= rows[-1][0]+450]
            heap = [r[4] for r in rows]
            working = [s[2] for s in group]
            print("", mode, n, fps, low, times.get(mode, "n/a"),
                  fmt([r[2] for r in rows]), fmt([r[3] for r in rows]),
                  fmt([s[1] for s in group if s[1] >= 0]),
                  f"{fmt(heap)} / {fmt(heap, max)}",
                  f"{fmt(working)} / {fmt(working, max)}", "", sep=" | ")

if __name__ == "__main__":
    if len(sys.argv) < 3:
        raise SystemExit("Usage: report.py gpu.log trial.log [trial.log ...]")
    summarize(Path(sys.argv[1]), [Path(path) for path in sys.argv[2:]])
