"""Join Minecraft intervals to the contemporaneous Windows process samples."""
import collections
from pathlib import Path
from statistics import median
import sys

samples = []
for line in Path(sys.argv[1]).read_text().splitlines():
    row = line.split()
    if len(row)==4:
        samples.append(tuple(map(float,row)))
print("| Scenario | Frames | Median FPS | 1% low | Java CPU % | System CPU % | GPU engine % | Heap MiB | Working set MiB |")
print("|---|---:|---:|---:|---:|---:|---:|---:|---:|")
for name in sys.argv[2:]:
    loads = collections.defaultdict(list)
    for line in Path(name).read_text(encoding="utf-8",errors="replace").splitlines():
        if line.startswith("LOAD "):
            _, mode, *data = line.split()
            loads[mode].append(tuple(map(float,data)))
        if not line.startswith("TRIAL "):
            continue
        _, mode, n, fps, low = line.split()
        rows = loads.pop(mode, [])
        if not rows or mode in ("switch","screens","warm","saving","starting"):
            continue
        first, pid, *_ = rows[0]
        group = [s for s in samples if s[1]==pid and first-450<=s[0]<=rows[-1][0]+450]
        def metric(data):
            return round(median(data),1) if data else "n/a"
        print("",mode,n,fps,low,metric([r[2] for r in rows]),metric([r[3] for r in rows]),
              metric([s[2] for s in group if s[2]>=0]),metric([r[4] for r in rows]),metric([s[3] for s in group]),"",sep=" | ")
