# Cloud validation for VClip Studio 2.0

## Development checks at [d6e906e](https://github.com/kingshadow2010/VClip/commit/d6e906e5966e36a4315245fde5a15fc6293ebf3f)

**Keep 2.0 on the development branch.** Starting the encoder ahead of capture eliminated the observed queue overflow at startup. The machine still missed presentation deadlines, especially at 60 FPS. Treat frame holds separately from drops. A zero drop counter does not establish smooth playback.

### Changes under test

* [f675b8a](https://github.com/kingshadow2010/VClip/commit/f675b8a) skips unnecessary OpenGL state changes during readback. The packaged trial checks pixel orientation and state restoration with different pack offsets, row length, alignment, scissor and sRGB state.
* [4deb227](https://github.com/kingshadow2010/VClip/commit/4deb227) reuses the editor surface for export progress updates. Only the small status strip needs to change between interactions. Full draws logged during export and concurrent capture/export went from 8 and 18 at dba1501 to 3 and 2 at 3f8a257. These counts include initial or expensive draws, not all frames. Fewer slow draws did not eliminate frame spikes.
* [3f8a257](https://github.com/kingshadow2010/VClip/commit/3f8a257) primes the actual encoder process with three frames before opening its input to gameplay. The primer borrows one raw frame, contributes no playback time or statistics and never enters the recording. The first real frame must be independently decodable. A regression test decodes that frame and checks its luminance. Before the first measured gameplay window, queue drops fell from 46 to 0 at 30 FPS and from 35 to 0 at 60 FPS compared with 5a0c29c and dba1501 respectively. Gameplay throughput in these Serial GC runs fell from 25.90 to 19.18 and 56.16 to 53.16 FPS respectively. Startup improvement alone did not increase sustained throughput.
* [d6e906e](https://github.com/kingshadow2010/VClip/commit/d6e906e) reuses up to three decoded images per preview request. Neither the published image nor the image held by the renderer can be recycled by the decoder. Scopes invalidate by frame identity. At 640×360 BGR and 24 FPS this changes the backing pixel allocation from 15.82 MiB per second to at most 1.98 MiB per request. This calculation excludes decoder, Java2D, GPU and other buffers. Tests exercise a slow reader over 1,000 frames and a change of reader ownership.

### Windows Intel trials, Minecraft 1.21.11

Packaged Fabric, Java 21, i3-1115G4, four logical CPUs, about 8 GiB system RAM, Intel Quick Sync H.264, 1280×720 capture, audio off. Run `gradlew -Pmc=1.21.11 -PpackagedTrial verifyPackagedClient` with JVM properties `vclip.hiddenTrial=true`, `vclip.checkReadback=true` and `vclip.trialFps=30` or `60`. The shorter 30 FPS runs add `-PcapturePass`. Run `src/bench/verify_outputs.py` against each fresh output set before starting another trial. No personal media is included.

The benchmark JVM used a 192–960 MiB heap, four processors and Serial GC at 3f8a257. For d6e906e a local Gradle init script swapped `-XX:+UseSerialGC` for `-XX:+UseG1GC` and enabled GC and safepoint logging in the trial JVM. No launcher settings changed. **These are diagnostic comparisons.** The collector, preview code and background load varied. System CPU during 30 FPS gameplay changed from 100% to 69%. The trials cannot attribute improvements to a single change or establish overhead relative to vanilla.

At 3f8a257 the 30 FPS manual file held its second picture from 0.033 to 0.967 s. The game logged a 917.62 ms frame and a contemporaneous 851.61 ms full collection (CodeCache GC Threshold, 851.74 ms safepoint). The equivalent G1 stage had an 85.67 ms worst game frame. The manual file averaged 29.40 visible frames/s with no holds of 100 ms or longer. The first dashboard visit still had a 602.49 ms frame. The later dashboard visit during capture had a 117.29 ms maximum. The replay spanning the editor transition held a picture for 300 ms. The shorter F8 replay spanning window changes and screenshot collection held one for 700 ms. Do not extrapolate the manual result to all replay clips.

Tables use per-stage game frame times, mean sampled process and system CPU, and maximum sampled used Java heap. Encoded FPS counts real encoded frames over the window. Held slots repeat the previous picture to preserve timing. Drops count rejected frames. Latency and queue depth come from the capture diagnostics. Dashes mean unavailable. The startup stage here is encoder startup inside the world. It does not measure a fresh world load with replay already enabled.

All four Windows runs reported eight successful GL readback checks. The 3f8a257 60 FPS log ends during shutdown, so only its measured stages and checked files count as evidence. The other three completed Gradle successfully. A settings log split the d6e906e 60 FPS export timing line after `TIMES`. The next line contained the complete numeric row `export 8.49 12.31 38.95 71.11`.

### Saved files and transitions

FFprobe and decoded output checks on d6e906e, 720p. Visible pictures per second exclude leading decode-only frames. These are separate from encoded FPS within the shorter gameplay windows. They do not measure how much motion the source scene contains.

| Target | Output | Seconds | Visible pictures | Visible/s | Held slots | Holds ≥100 ms | Longest hold ms |
|---:|---|---:|---:|---:|---:|---:|---:|
| 30 | Manual | 16.767 | 493 | 29.40 | 10 | 0 | 66.67 |
| 30 | Replay | 30.000 | 863 | 28.77 | 37 | 6 | 300.00 |
| 30 | F8 after resize | 12.733 | 306 | 24.03 | 76 | 14 | 700.00 |
| 60 | Manual | 15.567 | 838 | 53.83 | 96 | 2 | 216.67 |
| 60 | Replay | 30.000 | 1579 | 52.63 | 221 | 6 | 216.67 |
| 60 | F8 after resize | 12.517 | 633 | 50.57 | 118 | 5 | 316.67 |
| 60 | Export without recording | 30.000 | 1800 | 60.00 | 0 | 0 | 16.67 |
| 60 | Export during recording | 30.000 | 1800 | 60.00 | 0 | 0 | 16.67 |

The manual 60 FPS stage recorded a 1,165.42 ms worst game frame, with no corresponding JVM safepoint that long. The finalized file starts on a keyframe and ends at the last included frame. Its shorter maximum hold does not rule out a stall at either boundary. Both constant-rate exports decoded. A complete export clock does not restore pictures missed during capture. The edited F9 PNGs matched the expected clockwise rotation pixel for pixel. Home screenshots covered five window sizes. Visual inspection at 960×600 and 1366×768 showed populated media cards and working status readouts. At 960×600 the temporary saved-clip message covers part of the bottom row.

### Hosted gameplay

The [30 FPS](https://github.com/kingshadow2010/VClip/actions/runs/53298356641/job/165058287998) and [60 FPS](https://github.com/kingshadow2010/VClip/actions/runs/53298356641/job/165058288027) jobs passed packaged-world checks including manual capture, replay, editing and export. Each trial exercised F7/F8/F9 through the game bindings and reported eight GL readback checks. The matching Fabric world without VClip (`bare`) reached only 22.35 and 17.71 median FPS respectively using llvmpipe software rendering. Compare each trial only to its own baseline. Neither VM could render enough frames to meet its recording target. No hardware throughput claim follows from these jobs.

### Stage measurements

<details>
<summary>3f8a257 · 60 FPS · Serial GC · shutdown log incomplete</summary>

| Stage | Median / 1% low FPS | p95 / p99 / max ms | CPU game / system % | Peak sampled heap MiB | Encoded FPS | Held / drops | Latency ms / depth |
|---|---:|---:|---:|---:|---:|---:|---:|
| warm | 58.68 / 2.24 | 147.49 / 281.24 / 615.55 | 59.8 / 96.8 | 444 | — | — | — |
| idle | 71.08 / 14.66 | 27.90 / 56.20 / 95.44 | 32.2 / 56.5 | 477 | — | — | — |
| dashboard | 72.71 / 10.56 | 34.74 / 68.00 / 147.33 | 35.7 / 75.6 | 472 | — | — | — |
| paused | 76.84 / 6.79 | 29.06 / 57.63 / 820.11 | 24.1 / 56.4 | 478 | — | — | — |
| preview | 69.77 / 8.68 | 50.89 / 87.25 / 181.91 | 24.9 / 86.5 | 506 | — | — | — |
| export | 62.65 / 2.38 | 78.28 / 217.62 / 2168.80 | 16.1 / 99.6 | 523 | — | — | — |
| starting | 78.78 / 9.11 | 31.30 / 67.39 / 239.12 | 22.9 / 100.0 | 517 | — | — | — |
| capture | 79.52 / 14.10 | 26.36 / 60.45 / 90.27 | 26.6 / 99.2 | 531 | 53.16 | 98 / 0 | 36.81 / 0 |
| manual | 53.18 / 5.35 | 66.13 / 149.09 / 318.04 | 19.4 / 100.0 | 538 | 34.05 | 439 / 0 | 50.51 / 0 |
| live-dashboard | 53.78 / 4.84 | 55.73 / 125.67 / 253.31 | 24.2 / 100.0 | 459 | 35.41 | 176 / 0 | 48.17 / 0 |
| capture-preview | 28.06 / 1.79 | 118.96 / 209.36 / 1142.56 | 16.4 / 100.0 | 560 | 19.59 | 567 / 0 | 69.27 / 0 |
| capture-export | 65.54 / 4.82 | 49.58 / 116.61 / 678.30 | 21.0 / 98.7 | 567 | 42.44 | 1031 / 0 | 40.78 / 0 |
| saving | 70.28 / 19.13 | 22.91 / 49.74 / 52.32 | 33.7 / 95.2 | 436 | — | — | — |

</details>

<details>
<summary>3f8a257 · 30 FPS · Serial GC · capture pass</summary>

| Stage | Median / 1% low FPS | p95 / p99 / max ms | CPU game / system % | Peak sampled heap MiB | Encoded FPS | Held / drops | Latency ms / depth |
|---|---:|---:|---:|---:|---:|---:|---:|
| warm | 21.37 / 1.57 | 440.53 / 604.27 / 666.85 | 38.7 / 100.0 | 441 | — | — | — |
| idle | 38.49 / 2.04 | 110.20 / 373.21 / 565.89 | 19.1 / 100.0 | 469 | — | — | — |
| dashboard | 24.81 / 1.72 | 215.54 / 351.86 / 676.19 | 18.2 / 100.0 | 466 | — | — | — |
| starting | 38.15 / 3.30 | 116.86 / 211.17 / 395.35 | 16.3 / 100.0 | 477 | — | — | — |
| capture | 47.71 / 3.27 | 88.18 / 184.90 / 455.70 | 18.3 / 100.0 | 492 | 19.18 | 148 / 0 | 68.02 / 0 |
| manual | 59.49 / 3.25 | 56.42 / 137.32 / 917.62 | 21.2 / 98.7 | 525 | 22.82 | 125 / 0 | 61.18 / 0 |
| live-dashboard | 66.10 / 11.74 | 34.88 / 59.06 / 113.42 | 29.1 / 97.8 | 438 | 28.24 | 13 / 0 | 47.21 / 0 |
| capture-preview | 68.56 / 12.11 | 33.52 / 66.29 / 119.30 | 24.0 / 89.2 | 538 | 27.81 | 33 / 0 | 49.01 / 0 |
| saving | 63.91 / 11.89 | 36.97 / 42.23 / 110.87 | 25.8 / 98.8 | 457 | — | — | — |

</details>

<details>
<summary>d6e906e · 30 FPS · G1 · capture pass</summary>

| Stage | Median / 1% low FPS | p95 / p99 / max ms | CPU game / system % | Peak sampled heap MiB | Encoded FPS | Held / drops | Latency ms / depth |
|---|---:|---:|---:|---:|---:|---:|---:|
| warm | 63.67 / 1.64 | 121.12 / 351.63 / 923.57 | 47.0 / 85.9 | 451 | — | — | — |
| idle | 63.88 / 18.29 | 25.82 / 45.02 / 76.42 | 21.5 / 54.6 | 458 | — | — | — |
| dashboard | 63.34 / 3.53 | 46.66 / 166.37 / 602.49 | 33.5 / 95.2 | 490 | — | — | — |
| starting | 64.65 / 14.91 | 24.09 / 50.45 / 114.35 | 25.7 / 77.5 | 500 | — | — | — |
| capture | 65.11 / 11.49 | 34.75 / 56.95 / 194.77 | 19.8 / 69.0 | 505 | 28.56 | 20 / 0 | 47.42 / 0 |
| manual | 64.59 / 16.54 | 23.08 / 49.64 / 85.67 | 17.5 / 50.1 | 493 | 29.41 | 10 / 0 | 44.78 / 0 |
| live-dashboard | 64.87 / 15.37 | 28.51 / 45.66 / 117.29 | 23.6 / 65.1 | 531 | 28.89 | 7 / 0 | 45.40 / 0 |
| capture-preview | 65.98 / 12.99 | 26.18 / 53.30 / 114.98 | 26.6 / 73.1 | 528 | 28.17 | 28 / 0 | 46.89 / 0 |
| saving | 57.82 / 8.37 | 38.01 / 70.38 / 119.49 | 30.5 / 95.0 | 410 | — | — | — |

</details>

<details>
<summary>d6e906e · 60 FPS · G1</summary>

| Stage | Median / 1% low FPS | p95 / p99 / max ms | CPU game / system % | Peak sampled heap MiB | Encoded FPS | Held / drops | Latency ms / depth |
|---|---:|---:|---:|---:|---:|---:|---:|
| warm | 62.46 / 1.82 | 79.26 / 302.42 / 975.92 | 54.9 / 93.2 | 450 | — | — | — |
| idle | 72.89 / 5.94 | 40.07 / 84.00 / 453.41 | 28.8 / 92.3 | 473 | — | — | — |
| dashboard | 117.97 / 15.24 | 14.67 / 37.63 / 170.67 | 32.0 / 66.8 | 500 | — | — | — |
| paused | 118.92 / 28.07 | 10.91 / 26.59 / 46.43 | 24.6 / 37.8 | 472 | — | — | — |
| preview | 118.63 / 26.93 | 11.11 / 32.61 / 54.85 | 25.5 / 42.2 | 508 | — | — | — |
| export | 117.73 / 21.77 | 12.31 / 38.95 / 71.11 | 27.5 / 82.3 | 514 | — | — | — |
| starting | 115.51 / 22.10 | 17.31 / 35.42 / 85.53 | 34.2 / 74.2 | 513 | — | — | — |
| capture | 117.10 / 17.53 | 14.23 / 34.84 / 150.68 | 29.7 / 65.3 | 505 | 56.64 | 48 / 0 | 28.46 / 0 |
| manual | 90.89 / 5.93 | 22.47 / 47.91 / 1165.42 | 22.7 / 71.1 | 509 | 50.07 | 97 / 0 | 31.74 / 0 |
| live-dashboard | 67.12 / 4.99 | 62.05 / 105.30 / 284.99 | 27.4 / 100.0 | 542 | 35.52 | 176 / 0 | 43.02 / 0 |
| capture-preview | 72.09 / 6.68 | 39.10 / 80.39 / 464.67 | 23.3 / 99.2 | 542 | 43.46 | 229 / 0 | 36.93 / 0 |
| capture-export | 73.38 / 10.24 | 25.81 / 60.58 / 237.10 | 25.3 / 99.5 | 562 | 52.15 | 257 / 0 | 35.01 / 0 |
| saving | 67.31 / 16.51 | 24.71 / 43.30 / 73.21 | 21.8 / 100.0 | 472 | — | — | — |

</details>

<details>
<summary>d6e906e · hosted Linux · 30 FPS</summary>

| Stage | Median / 1% low FPS | p95 / p99 / max ms | CPU game / system % | Peak sampled heap MiB | Encoded FPS | Held / drops | Latency ms / depth |
|---|---:|---:|---:|---:|---:|---:|---:|
| warm | 20.02 / 4.15 | 73.41 / 118.15 / 507.60 | 75.1 / 74.9 | 510 | — | — | — |
| bare | 22.35 / 17.86 | 50.93 / 52.54 / 63.75 | 73.6 / 73.2 | 511 | — | — | — |
| idle | 21.18 / 15.64 | 52.98 / 59.65 / 66.59 | 73.4 / 73.0 | 478 | — | — | — |
| dashboard | 20.26 / 10.55 | 61.68 / 70.22 / 113.91 | 75.2 / 75.4 | 479 | — | — | — |
| paused | 20.42 / 15.68 | 55.74 / 59.32 / 70.71 | 75.3 / 75.4 | 477 | — | — | — |
| preview | 19.99 / 15.67 | 56.28 / 61.06 / 65.97 | 74.3 / 75.7 | 483 | — | — | — |
| export | 16.70 / 13.02 | 68.25 / 73.93 / 78.61 | 60.1 / 82.9 | 483 | — | — | — |
| starting | 20.29 / 16.94 | 53.78 / 57.40 / 59.92 | 70.9 / 76.0 | 483 | — | — | — |
| capture | 20.14 / 16.08 | 53.83 / 60.48 / 62.77 | 71.4 / 74.8 | 478 | 19.95 | 140 / 0 | 57.79 / 0 |
| manual | 20.28 / 6.07 | 53.12 / 57.02 / 475.44 | 70.7 / 74.1 | 501 | 19.77 | 174 / 0 | 58.07 / 0 |
| live-dashboard | 18.91 / 14.01 | 63.83 / 67.02 / 75.08 | 71.3 / 76.5 | 463 | 18.38 | 82 / 0 | 62.12 / 0 |
| capture-preview | 18.51 / 14.95 | 58.32 / 64.53 / 68.63 | 72.0 / 76.7 | 547 | 18.21 | 164 / 0 | 63.06 / 0 |
| capture-export | 15.44 / 12.38 | 72.88 / 77.84 / 81.88 | 58.3 / 84.9 | 563 | 15.12 | 203 / 0 | 75.28 / 0 |
| saving | 19.64 / 14.47 | 62.54 / 64.38 / 69.09 | 65.9 / 80.6 | 384 | — | — | — |

</details>

<details>
<summary>d6e906e · hosted Linux · 60 FPS</summary>

| Stage | Median / 1% low FPS | p95 / p99 / max ms | CPU game / system % | Peak sampled heap MiB | Encoded FPS | Held / drops | Latency ms / depth |
|---|---:|---:|---:|---:|---:|---:|---:|
| warm | 16.72 / 2.97 | 111.05 / 166.30 / 606.25 | 77.7 / 78.3 | 473 | — | — | — |
| bare | 17.71 / 13.91 | 65.50 / 68.21 / 75.60 | 74.0 / 74.6 | 448 | — | — | — |
| idle | 17.67 / 12.62 | 67.08 / 74.93 / 82.87 | 73.4 / 73.8 | 482 | — | — | — |
| dashboard | 16.90 / 9.13 | 78.01 / 95.83 / 129.77 | 74.8 / 76.3 | 487 | — | — | — |
| paused | 17.19 / 13.20 | 68.00 / 71.93 / 81.13 | 73.8 / 74.7 | 489 | — | — | — |
| preview | 16.53 / 11.50 | 71.55 / 77.65 / 93.99 | 73.4 / 76.0 | 491 | — | — | — |
| export | 13.03 / 9.83 | 91.03 / 98.79 / 104.61 | 59.8 / 84.1 | 499 | — | — | — |
| starting | 16.19 / 13.06 | 71.65 / 76.01 / 76.77 | 70.2 / 77.1 | 494 | — | — | — |
| capture | 16.36 / 13.30 | 68.03 / 70.49 / 81.02 | 71.2 / 74.9 | 485 | 16.28 | 614 / 0 | 71.76 / 0 |
| manual | 16.32 / 12.30 | 69.20 / 76.80 / 82.48 | 70.9 / 75.0 | 507 | 16.00 | 747 / 0 | 72.79 / 0 |
| live-dashboard | 15.66 / 9.33 | 84.04 / 93.95 / 114.51 | 71.0 / 77.4 | 514 | 14.91 | 318 / 0 | 77.70 / 0 |
| capture-preview | 15.25 / 4.55 | 76.09 / 81.82 / 495.71 | 71.6 / 77.5 | 472 | 14.41 | 638 / 0 | 80.15 / 0 |
| capture-export | 12.12 / 8.56 | 98.98 / 111.39 / 123.99 | 58.9 / 85.8 | 548 | 11.82 | 1108 / 0 | 97.08 / 0 |
| saving | 15.41 / 11.70 | 76.80 / 81.86 / 85.51 | 69.3 / 79.2 | 537 | — | — | — |

</details>

### Windows reference without VClip

The Windows Fabric development client completed `gradlew -Pmc=1.21.11 -Pbench -Pbare runClient` without VClip. It used the same isolated world, view distance 4, simulation distance 5, 120 FPS cap, yaw 45°, pitch 10° and a 960 MiB maximum heap with G1. System CPU averaged 99.8% during the measured window. Long frames also occurred without the recorder. The launch environment and background load differed from the packaged runs, so subtracting these numbers would give a misleading estimate of VClip overhead.

| Stage | Median / 1% low FPS | p95 / p99 / max ms | CPU game / system % | Peak sampled heap MiB | Encoded FPS | Held / drops | Latency ms / depth |
|---|---:|---:|---:|---:|---:|---:|---:|
| bare | 89.75 / 4.01 | 58.79 / 106.20 / 707.01 | 24.1 / 99.8 | 504 | — | — | — |

### Build and compatibility

* [Strict build matrix](https://github.com/kingshadow2010/VClip/actions/runs/53298356637) passed all 16 target jobs. Each of 1.21, 1.21.1 through 1.21.11 and 26.1 through 26.4 reported 130 JUnit cases, 125 passed and five skipped (two Windows capture and three workspace fixtures). All 16 logs contained JAR metadata validation and `VCLIP_STARTUP_OK`. This checks packaged Fabric startup. Gameplay trials were limited to 1.21.11. Publishing jobs were skipped.
* Windows `gradlew.bat --dependency-verification strict --max-workers=2 -Pmc=1.21.11 clean build` passed with the same counts. `node --test "ci/*.test.mjs"` passed 16/16 and `python -B -m unittest discover -s src/bench -p test_verify_outputs.py` passed 8/8. The local 1.21.11 development JAR passed `node ci/check-jar.mjs 1.21.11 2.0.0-dev.1 <jar> --development` with Git's unzip on PATH. SHA-256 before and after the clean build was `43c3c6ad919a6800cbc89bffcf84d89eef23e34aa0ded6a75f3d494c67f3afd3`. This digest applies only to this local binary.
* [Hosted Windows capture](https://github.com/kingshadow2010/VClip/actions/runs/53298356641/job/165058287637) still failed. Eight diagnostics passed, but both actual capture tests reported D3D11 device unavailable. No supported graphics device was demonstrated in that session.
* The five skipped cases passed separately on Windows. With `VCLIP_STUDIO_SAMPLES=run/bench`, `test --tests dev.vclip.gui.WorkspaceTest` passed all three cases using media from the isolated game. They covered Home collections, editing and export, and image rotation with the original retained.
* With `VCLIP_TEST_WINDOW=1`, `test --tests dev.vclip.WindowCaptureTest.captureAndFinalize` captured at least 360 pictures from the animated test window. FFprobe's decoded frame count matched the trimmed replay. This does not certify sustained 120 FPS.
* With separate user authorization and `VCLIP_TEST_DISPLAY=1` for just that process, `test --tests dev.vclip.WindowCaptureTest.displayToReplay` passed. The primary monitor supplied at least 30 encoded pictures and a nonempty in-memory replay at 480p. No monitor footage was saved or uploaded. This verifies the two capture paths on this Windows PC, not on the hosted runner. It does not exercise driver loss, display hot plug or extended desktop recording.

### Release status

The remaining performance work is to isolate the intermittent long frame times under repeatable load and verify sustained 30 and 60 FPS on a dedicated graphics host. A short hidden-client run is not a long-session, GPU utilization, physical microphone, A/V synchronization, or cross-vendor test. Check device loss and recovery on compatible Windows hardware. Recheck publisher signatures, native licenses, release hashes and distribution approvals before proposing a candidate. No merge, tag, upload or changes to the existing releases were made.

## Previous decision for `studio/2.0` at [5a0c29c](https://github.com/kingshadow2010/VClip/commit/5a0c29c4323b0377ccbb8d5de872748292e2fb46)

**Development build only.** All 16 targets passed the strict build and packaged startup checks. The Windows graphics job failed. We also measured missed video frames and large stalls under load. Keep the release on hold. No changes to main, release tags, platform projects or existing releases.

### Checks on this revision

* [Candidate matrix](https://github.com/kingshadow2010/VClip/actions/runs/52986500732) — 1.21, every patch from 1.21.1 to 1.21.11, and 26.1, 26.2, 26.3 and 26.4. Each target ran 126 JUnit cases with 121 passes, zero failures and five expected skips (three workspace trials requiring captured media and two Windows capture tests). Each passed the JAR checks and loaded its packaged mod with Fabric under Linux. All 16 reported `VCLIP_STARTUP_OK` and a fresh, decoded 1280×720 dashboard screenshot. This covers launch, binding registration and initialization. Full gameplay coverage is confined to 1.21.11. Release-file checks passed. Publishing was skipped.
* [Packaged world, 30 FPS](https://github.com/kingshadow2010/VClip/actions/runs/52986500674/job/164058237041) and [60 FPS](https://github.com/kingshadow2010/VClip/actions/runs/52986500674/job/164058236466) passed the functional tests. Each used a fresh world and reopened it. The driver exercises the in-process Minecraft bindings for F7, F8 and F9, a manual take, replay saves, library operations, photo rotation, preview and exports. It resizes the window to 960×600, 1280×720, 1366×768, 1920×1080 and 2560×1440 with GUI scales 1, 2, 3, 2 and 4. Automated screenshots do not certify every control or physical key event.
* [Windows runner](https://github.com/kingshadow2010/VClip/actions/runs/52986500674/job/164058236989) — eight diagnostic tests passed. The two actual window and primary-display cases failed at D3D11 initialization. No supported display device was established there.
* Windows local clean build, Java 25 Gradle and Java 21 client — `gradlew.bat --dependency-verification strict --max-workers=2 -Pmc=1.21.11 clean build` passed 121/126 with the same five skips. The checked local `vclip-mc1.21.11-2.0.0-dev.1.jar` SHA-256 is `37d1cc9e06e3dba76a9fe498354e028a7fe664621e0396c4bb0f6b9466888189`. Do not use this digest for other builds. Generated 720p replay fixtures passed at 30 (libx264), 60 and 120 FPS (Intel QSV). A 120 FPS fixture only checks the encoder and container.
* `node --test "ci/*.test.mjs"` passed 16/16. `python -B -m unittest discover -s src/bench -p test_verify_outputs.py` passed 8/8. The media checker now uses the measured target when checking timestamps. Previously a 60 FPS input could be checked as 30 FPS.

### Verification inputs

Strict Gradle checks cover dependency metadata as well as binaries. Inventories from the [matrix before pinning](https://github.com/kingshadow2010/VClip/actions/runs/52981640365) and Windows were cross-checked against 2,627 publisher paths. These included 1,661 Fabric SHA-256 sidecars, 758 files from libraries.minecraft.net and 208 from Maven Central hashed over HTTPS. Clean runners exposed additional intermediary mappings, module metadata and POMs missed by warm caches. Those were checked and included before the green run. CI consumes the reviewed file without regenerating it. The wrapper passes validation separately.

The 858 trusted artifact entries are scoped to generated Loom mappings, split Minecraft artifacts and remapped Fabric API outputs. Check their source inputs when updating Loom or Minecraft. HTTPS hashes establish the content we pinned. Independent publisher signature verification is still open (`verify-signatures=false`). Recheck native licenses, signing, target-specific hashes and final metadata before a release.

Use a full build for `VCLIP_EDIT_FFMPEG`. Pointing this at the capture-only binaries failed 38 editor tests because filters were missing. The full Windows FFmpeg 9.1 archive used for these runs matched the [WinGet digest](https://github.com/microsoft/winget-pkgs/blob/master/manifests/g/Gyan/FFmpeg/9.1/Gyan.FFmpeg.installer.yaml) and was kept outside the mod. One earlier clean run also hit a Windows process launch denial and three insufficient-memory guards. Those failures are separate from the successful strict rerun.

### Windows checks omitted by the standard build

* The three `dev.vclip.gui.WorkspaceTest` tests passed against media captured by the disposable 1.21.11 client (`VCLIP_STUDIO_SAMPLES=run/bench`). They exercised Home collections, editing and export, and a pixel comparison for the rotated photo with its original retained.
* `dev.vclip.WindowCaptureTest.captureAndFinalize` passed using `VCLIP_TEST_WINDOW=1` and the verified full FFmpeg after a Windows access denial launching a different executable. The test used a dedicated animated window handle, captured at least 360 encoded pictures, finalized a short replay and compared FFprobe's count to the trimmed snapshot. It requests 120 FPS but does not certify sustained 120 FPS. The isolated window path passed on this PC. The primary display was deliberately excluded to protect private content. Device loss, multi-display changes and recovery need a separate graphics session.

## What changed and how it was measured

* A stalled capture pipe could discard a queued frame while waiting for the next input. Reclamation now waits for incoming bytes and only drops an unclaimed queued frame. An encoder-owned frame stays untouched. Capture and device failures surface diagnostics without changing the selected source.
* Replay saves scan backwards once to find the retained keyframe range. Ordering happens after the lock. Manual takes reuse a file handle within each keyframe-aligned run. See `ReplaySnapshotTest` and `TakeRunTest`.
* Paused seeks validate visible samples and LUTs and abandon stale work. Playback and export keep full-project validation. A missing offline clip elsewhere on the timeline no longer prevents previewing an intact part of the project.
* OpenGL readback reuses the mapped view and does less state work. Both matched profiles require eight readback checks covering orientation, pixel channels, timestamps and state restoration before measurement. The forced synchronization for those checks is outside the measured interval.
* At 60 FPS, presentations 26 and 34 ms after the first frame previously rounded into the same slot. The GL pacer now accepts a late presentation within an extra quarter-frame capped at 4 ms. The queue carries that slot through to the encoder. The original timebase and timestamps stay intact. A missed slot holds the last picture without sending duplicate pixels to FFmpeg. The Windows pipe continues to use arrival times. The targeted pacing, replay and snapshot run passed 17 tests.

### Component timings

Windows, JDK 25, 128 MiB heap, `fe6d528` → `37dac84`. Median per operation from 21 batches after eight warmups. Allocated bytes come from the current thread's allocation counter. The snapshot case used 800 operations per batch, 32 seconds of input, 30 seconds retained and two-second keyframes. Repeat saves start after the 31-second cut. Each seek batch made 12 paused validation and span plans on 16 repeated PNG sources with one visible layer. This excludes decoding, texture upload and UI work. Local load varied during the run.

| Operation | Before µs | After µs | Before bytes | After bytes |
|---|---:|---:|---:|---:|
| Snapshot 30 FPS | 8.180 | 7.491 | 15,048 | 3,936 |
| Repeat 30 FPS | 5.410 | 0.731 | 8,280 | 456 |
| Snapshot 60 FPS | 21.086 | 19.586 | 29,880 | 7,776 |
| Repeat 60 FPS | 9.236 | 1.230 | 16,440 | 816 |
| Seek 100 edits | 7,162 | 521 | 677,761 | 44,264 |
| Seek 256 edits | 5,561 | 364 | 673,728 | 43,720 |
| Seek 500 edits | 6,275 | 381 | 676,394 | 43,696 |
| Seek 1,000 edits | 3,720 | 338 | 676,362 | 43,696 |

### Packaged game on hosted Linux

Xvfb and software rendering. Each row used a separate runner. The bare Fabric reference in each row uses the same world without VClip. The first two rows are from the [previous trial](https://github.com/kingshadow2010/VClip/actions/runs/52981640283). Changes in bare FPS are too large to attribute differences between hosts to the mod. Entries after the bare reference are encoded pictures per second / held slots. The five measured windows each had zero queue drops. Pre-window losses are separate.

| Revision / target | Bare median / 1% low | Replay | Manual | Live dashboard | + Preview | + Export |
|---|---:|---:|---:|---:|---:|---:|
| 37dac84 / 30 | 17.66 / 11.93 | 15.91 / 196 | 16.44 / 232 | 14.86 / 106 | 14.92 / 211 | 12.06 / 271 |
| 5a0c29c / 30 | 28.96 / 18.31 | 23.28 / 94 | 23.97 / 104 | 22.10 / 55 | 21.86 / 113 | 17.42 / 177 |
| 37dac84 / 60 | 20.23 / 16.11 | 18.58 / 583 | 18.80 / 700 | 17.28 / 300 | 17.17 / 600 | 13.68 / 846 |
| 5a0c29c / 60 | 12.87 / 10.26 | 12.15 / 673 | 12.10 / 816 | 11.23 / 349 | 10.84 / 690 | 8.74 / 1,223 |

### Windows Intel Quick Sync in Minecraft 1.21.11

Packaged client, isolated world and game framebuffer, hidden GLFW window, 1280×720, 30-second buffer, view distance 4, simulation distance 5 and 120 FPS cap. The 60 FPS comparison used the same input recording, trial driver and world on the same machine. The baseline JAR rebuilt from `37dac84` matched its original SHA-256. A previous visible-window trial stopped when submissions ceased during the dashboard phase. It is excluded from the matched pair. The revised test used `dba1501`. Subsequent commits updated verification inputs and the media checker. The 30 FPS run used `5a0c29c` and added JVM pause logging. All use the test harness's Serial GC with a 960 MiB maximum heap.

CPU is mean sampled game process / system, heap is peak sampled used Java heap, and latency is mean encoder submission-to-access-unit time. Depth is the maximum observed on render samples and can miss short queue bursts. The render 1% low uses the mean of the slowest frame times. Idle means VClip installed with recording disabled. A dash means no recording measurement for that window.

<details>
<summary>60 FPS before pacing adjustment</summary>

| Stage | Median / 1% low FPS | p95 / p99 / max ms | CPU game / system % | Peak sampled heap MiB | Encoded FPS | Held / drops | Latency ms / depth |
|---|---:|---:|---:|---:|---:|---:|---:|
| warm | 116.62 / 4.06 | 17.50 / 75.53 / 1601.48 | 47.3 / 68.0 | 470 | — | — | — |
| idle | 118.66 / 29.51 | 10.70 / 15.78 / 40.56 | 22.9 / 39.1 | 480 | — | — | — |
| dashboard | 118.10 / 21.26 | 13.75 / 36.43 / 67.82 | 26.6 / 62.1 | 483 | — | — | — |
| paused | 118.24 / 25.89 | 11.02 / 20.57 / 52.39 | 23.0 / 50.6 | 488 | — | — | — |
| preview | 118.27 / 21.76 | 11.70 / 36.93 / 75.99 | 26.3 / 51.3 | 471 | — | — | — |
| export | 116.96 / 13.88 | 18.94 / 42.97 / 212.14 | 25.5 / 84.1 | 498 | — | — | — |
| starting | 115.47 / 18.16 | 18.18 / 38.26 / 101.40 | 30.1 / 85.8 | 491 | — | — | — |
| capture | 116.18 / 13.84 | 16.30 / 44.17 / 391.46 | 29.9 / 92.4 | 505 | 54.76 | 74 / 0 | 31.53 / 0 |
| manual | 116.72 / 17.53 | 14.80 / 42.32 / 106.43 | 27.8 / 76.1 | 510 | 55.95 | 69 / 0 | 30.50 / 0 |
| live-dashboard | 115.85 / 22.12 | 16.55 / 31.03 / 55.36 | 31.0 / 70.5 | 523 | 56.20 | 26 / 0 | 29.68 / 0 |
| capture-preview | 113.24 / 18.56 | 18.80 / 36.51 / 115.86 | 31.9 / 83.0 | 546 | 51.55 | 78 / 0 | 32.72 / 0 |
| capture-export | 113.67 / 16.63 | 22.34 / 47.04 / 191.38 | 27.8 / 98.7 | 565 | 52.59 | 343 / 0 | 36.34 / 0 |
| saving | 117.04 / 27.61 | 13.97 / 17.71 / 47.23 | 30.9 / 99.1 | 578 | — | — | — |

</details>

<details>
<summary>60 FPS with revised pacing</summary>

| Stage | Median / 1% low FPS | p95 / p99 / max ms | CPU game / system % | Peak sampled heap MiB | Encoded FPS | Held / drops | Latency ms / depth |
|---|---:|---:|---:|---:|---:|---:|---:|
| warm | 115.32 / 7.00 | 27.60 / 78.86 / 270.67 | 49.8 / 73.5 | 478 | — | — | — |
| idle | 117.71 / 19.80 | 15.79 / 39.24 / 72.66 | 25.9 / 76.0 | 462 | — | — | — |
| dashboard | 116.74 / 17.85 | 19.80 / 42.43 / 84.11 | 29.0 / 71.4 | 483 | — | — | — |
| paused | 118.43 / 23.93 | 12.34 / 26.97 / 80.67 | 22.2 / 54.1 | 474 | — | — | — |
| preview | 118.32 / 25.37 | 11.66 / 24.13 / 58.88 | 24.8 / 50.3 | 483 | — | — | — |
| export | 117.60 / 11.13 | 15.10 / 39.07 / 695.22 | 26.7 / 85.9 | 492 | — | — | — |
| starting | 116.90 / 16.37 | 13.35 / 36.29 / 133.44 | 27.0 / 75.4 | 441 | — | — | — |
| capture | 116.12 / 15.57 | 13.84 / 38.33 / 174.21 | 26.6 / 65.0 | 509 | 56.16 | 54 / 0 | 30.12 / 0 |
| manual | 112.90 / 15.00 | 19.88 / 47.39 / 225.33 | 27.2 / 88.1 | 518 | 54.63 | 91 / 0 | 32.05 / 0 |
| live-dashboard | 115.11 / 16.96 | 23.15 / 42.22 / 107.14 | 27.6 / 73.5 | 538 | 54.66 | 38 / 0 | 30.78 / 0 |
| capture-preview | 115.38 / 24.60 | 14.42 / 28.36 / 57.95 | 30.4 / 73.3 | 544 | 57.80 | 31 / 0 | 28.92 / 0 |
| capture-export | 114.98 / 15.12 | 19.95 / 45.40 / 199.51 | 29.3 / 93.4 | 564 | 54.10 | 143 / 0 | 32.65 / 0 |
| saving | 117.65 / 31.51 | 11.23 / 13.90 / 42.12 | 25.1 / 72.7 | 424 | — | — | — |

</details>

<details>
<summary>30 FPS with CPU saturation and pause tracing</summary>

| Stage | Median / 1% low FPS | p95 / p99 / max ms | CPU game / system % | Peak sampled heap MiB | Encoded FPS | Held / drops | Latency ms / depth |
|---|---:|---:|---:|---:|---:|---:|---:|
| warm | 19.44 / 0.55 | 614.42 / 1183.58 / 1827.20 | 36.6 / 100.0 | 400 | — | — | — |
| idle | 65.32 / 2.68 | 69.78 / 182.31 / 722.96 | 46.3 / 99.2 | 468 | — | — | — |
| dashboard | 73.63 / 6.96 | 47.98 / 84.11 / 260.79 | 35.1 / 96.0 | 481 | — | — | — |
| paused | 73.51 / 6.21 | 54.55 / 118.16 / 258.07 | 25.7 / 94.2 | 490 | — | — | — |
| preview | 71.40 / 5.62 | 45.58 / 119.95 / 335.71 | 28.9 / 92.6 | 489 | — | — | — |
| export | 65.03 / 2.41 | 63.94 / 163.26 / 2736.60 | 19.8 / 99.7 | 494 | — | — | — |
| starting | 62.65 / 3.81 | 61.44 / 150.37 / 348.24 | 20.4 / 100.0 | 448 | — | — | — |
| capture | 66.62 / 6.95 | 47.39 / 108.95 / 215.83 | 20.5 / 99.5 | 488 | 25.90 | 73 / 0 | 56.69 / 0 |
| manual | 50.14 / 1.15 | 166.55 / 531.22 / 1494.52 | 13.5 / 100.0 | 499 | 13.53 | 282 / 0 | 92.66 / 0 |
| live-dashboard | 33.73 / 0.13 | 118.92 / 119.62 / 7864.07 | 19.4 / 96.6 | 443 | 2.70 | 16 / 0 | 722.83 / 0 |
| capture-preview | 49.36 / 1.96 | 108.23 / 267.45 / 671.12 | 18.1 / 99.0 | 524 | 17.17 | 429 / 0 | 80.70 / 0 |
| capture-export | 61.78 / 3.51 | 70.60 / 186.39 / 610.41 | 18.7 / 99.9 | 554 | 21.47 | 550 / 0 | 65.01 / 0 |
| saving | 50.30 / 2.92 | 55.30 / 234.98 / 342.12 | 15.8 / 100.0 | 541 | — | — | — |

</details>

The GL pacing change helped in some windows but the results are mixed. Replay throughput rose from 54.76 to 56.16 pictures/s and replay plus preview from 51.55 to 57.80. Manual and live-dashboard throughput fell by 1.32 and 1.54 pictures/s respectively. System load and export durations differed, so compare rates rather than raw totals alone. All five measured windows had zero queue drops in all three runs. Cumulative drops already reached 37, 35 and 46 respectively before the first measured window. Do not count those as zero. A zero drop count does not imply every presentation arrived.

The 30 FPS trial is a stress case. Even idle, system CPU averaged 99.2%. With `-Xlog:gc*,safepoint`, the live-dashboard load samples at 17:15:04.153 and 17:15:11.807 bracketed a 7,381 ms JVM safepoint. Full GC 63, triggered by the code cache threshold, occupied 7,373 ms. This accounts for most of the 7,864 ms frame. Another 1,703 ms allocation safepoint coincided with warmup. There was no comparable multi-second safepoint to explain the 2,737 ms export outlier. In the 60 FPS revised run, one editor draw during export took 645 ms. More tracing is needed to isolate that spike and the historical 5.89 FPS low. This evidence does not identify a common cause or establish acceptable performance on an unloaded machine.

### Files and presentation timing

For each matched run, `python -B src/bench/verify_outputs.py matched.log --ffmpeg <full-ffmpeg> --ffprobe <ffprobe>` checked presentation times, decoded every visible picture with error checks, compared both exports and checked a lossless clockwise RGB rotation. MP4 edit lists can hide pictures required for decoding the first visible frame. The held counts below refer to the visible stream, independent of the live window counters.

| Run and file | Seconds | Visible / stored | Held slots | p99 / longest presentation ms |
|---|---:|---:|---:|---:|
| Before 60 manual | 16.683 | 933 / 933 | 68 | 50 / 117 |
| Before 60 replay | 30.000 | 1,583 / 1,611 | 217 | 50 / 100 |
| Before 60 F8 | 12.550 | 662 / 713 | 91 | 83 / 267 |
| Revised 60 manual | 16.317 | 888 / 888 | 91 | 50 / 217 |
| Revised 60 replay | 30.000 | 1,648 / 1,665 | 152 | 50 / 200 |
| Revised 60 F8 | 12.483 | 661 / 706 | 88 | 67 / 333 |
| Loaded 30 manual | 16.300 | 209 / 209 | 280 | 633 / 1,433 |
| Loaded 30 replay | 29.967 | 683 / 700 | 216 | 233 / 600 |
| Loaded 30 F8 | 13.833 | 243 / 253 | 172 | 500 / 767 |

Both 30-second exports per run decoded with all 1,800 or 900 output pictures as appropriate. Constant-rate export can still contain repeated content. The revised full 60 FPS replay finalized in 653 ms and the shorter F8 clip in 526 ms. The loaded 30 FPS saves took 2,190 and 3,482 ms. Separately, a local fresh-world software capture decoded 892 visible pictures over 30 seconds and 237 over five seconds at the 60 FPS target. These game captures contain no audio. Real device audio sync, hardware fallback under device loss and long recording sessions remain unqualified.

### Next verification gates

1. Repeat the paired trial with low background CPU load, per-frame tracing, GPU telemetry and process memory counters. Include a matched no-mod reference, longer soak, encoder warm-up, repeated export, and a visible window. Retain both tails and failures.
2. Exercise window and primary display on an isolated Windows GPU session, including static content, resize, device loss, retry and shutdown. Check microphone and system audio only with explicit consent, using an audiovisual sync cue. Repeat on AMD and NVIDIA.
3. Exercise longer edits, crash recovery and cancellation in packaged clients across more targets. The 1,000-edit component timing does not qualify playback or export at that size.
4. Review dependency signatures and release artifacts. The [previous read-only check](https://github.com/kingshadow2010/VClip/actions/runs/52744817492) did not establish Modrinth approval or upload permission. Recheck the existing [Modrinth](https://modrinth.com/mod/vclip) and [CurseForge](https://www.curseforge.com/minecraft/mc-mods/vclip) projects before any promotion. A green build does not authorize publication.

---

The remaining sections preserve older measurements. Use the revision above for the current decision.

## Previous verification

**Development revision [8053a7c](https://github.com/kingshadow2010/VClip/commit/8053a7c68249722e55edb8d2b4c95d63808597a3).** Production is blocked. [Main](https://github.com/kingshadow2010/VClip/commit/19802d4c644aeb3d5fc792f5c7798b2a7d748e37) was preserved as `backup/main-pre-studio-19802d4`. No merge, release tag, upload or listing change was made.

## What changed

* The shared editor and recorder build against 16 exact game and Fabric API combinations. The client port selects texture registration and draw calls, key handling, window access, screenshot and render-target APIs per game family. [Pins and first results](Production-audit.md).
* FFmpeg 6.1 can handle regularly spaced gaps in replay timestamps without reading a file of filter arguments. Very long irregular timelines may still need a newer FFmpeg. Moving level measurement into the audio path fixed the missing tail in the media test.
* An opaque Studio screen used to render Minecraft's background before covering it. The 1.21 client skips that pass. Windows and Linux can lower FFmpeg worker priority without changing the encoder settings. The Linux test checks process priority and termination.
* The Windows capture process keeps the FFmpeg error reason, distinguishes missing device support and backs off before retrying. It never changes a window request to a monitor request.
* The Home save button and media library toolbar now reserve more horizontal space. About opens the existing Modrinth page.
* The [candidate workflow](../.github/workflows/candidate.yml) checks wrapper integrity, tests, launch, JAR contents and checksums. [Publication](2.0-release.md) has separate tag and project checks.

## Reading the benchmarks

[FrameTrial](../src/bench/java/dev/vclip/FrameTrial.java) and [MatchedTrial](../src/bench/java/dev/vclip/gui/MatchedTrial.java) reuse the disposable world for each workflow run. The Fabric-only baseline includes the measurement driver and Fabric API, runs on a development classpath and excludes VClip. It is not vanilla. VClip runs as a packaged mod. Each process warms up for 20 seconds after joining. The camera uses yaw 45 and pitch 10, render and simulation distances 4 and 5, VSync off and a 120 FPS cap. The runner uses Linux, Xvfb and software rendering, with libx264 for the matched capture windows. Audio devices and physical GPUs are outside this trial.

FPS is derived from median HUD frame intervals. The 1% low is the reciprocal of the mean of the slowest ceil(1%) intervals. CPU columns are medians of samples roughly 900 ms apart. Heap is the maximum observed Java heap usage, excluding native allocations, driver memory and external processes. Session RSS, GPU utilization, audio drift, hardware fallback and long-duration stability remain unmeasured.

### Changing runner speed

Compare a mode with its own run's idle measurement. Different runners can vary dramatically, even before VClip records a frame. None of these rows alone proves a causal speedup. Rows report median FPS and 1% low for the game and separately the actual encoded frame rate.

| Run | Fabric only | Idle | Dashboard | Active preview | Recording FPS | Recording FPS during export |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| [188d745](https://github.com/kingshadow2010/VClip/actions/runs/52740990241) | — | 21.32 / 16.79 | 9.06 / 6.16 | 9.07 / 7.03 | 19.65 | 6.82 |
| [47bfe34](https://github.com/kingshadow2010/VClip/actions/runs/52742050541) | — | 27.45 / 20.98 | 25.74 / 12.71 | 24.98 / 13.88 | 24.43 | 18.30 |
| [c6c8eb0](https://github.com/kingshadow2010/VClip/actions/runs/52742699723) | 27.18 / 16.12 | 27.02 / 20.03 | 24.96 / 12.51 | 22.89 / 16.05 | 22.55 | 16.75 |
| [a60cfc2](https://github.com/kingshadow2010/VClip/actions/runs/52743299275) | 16.79 / 12.99 | 16.88 / 13.10 | 16.18 / 9.26 | 16.18 / 11.71 | 15.53 | 11.11 |
| [8053a7c](https://github.com/kingshadow2010/VClip/actions/runs/52744817490) | 11.69 / 8.84 | 11.53 / 8.98 | 11.16 / 5.50 | 11.45 / 8.08 | 10.61 | 8.43 |

### How to interpret the change

At 188d745 the median frame interval was 46.91 ms idle and 110.43 ms on Home. After removing the redundant background pass at 47bfe34 the corresponding values were 36.43 and 38.86 ms. The dashboard cost relative to idle fell substantially on these runners. The earlier 5.89 FPS hardware result has not been reproduced under identical conditions. The two runs cannot isolate that spike or establish the impact on a physical GPU. Background priority also needs a controlled same-host on/off comparison.

## Test coverage by subsystem

| Subsystem | Assessment | What the evidence covers |
| --- | --- | --- |
| Replay, manual takes and screenshot | Partial | 1.21.11 in-world exercise. Additional checks cover stale frames, paused saves, bounded counters, settings migration, retention, queue stalls and encoder retry. No unattended long-session or driver-loss test. |
| Windows window and monitor capture | Blocked | [Both device tests failed](https://github.com/kingshadow2010/VClip/actions/runs/52744817490/job/163246787483). FFmpeg could not create a D3D11 device. The two failure-classification tests passed. Session-only desktop consent is covered separately. No source switching to work around this. |
| Dashboard, settings, photo and library | Partial | Tests cover resizing, hit maps, edits, draft retention, history, favorites, safe file paths, non-destructive photo edits and undo. Other game targets have only a startup and dashboard check in game. |
| Timeline, compound clips, projects | Partial | Synthetic tests cover 100, 256, 500 and 1,000 edits, round trips, seek, playback, delivery and cancellation. Other tests cover recovery, locks, linked editing, proxy lifetime and history. This does not establish sustained 4K playback or responsiveness on large real projects. |
| Compositing and motion | Partial | Tests compare decoded output for animated geometry, grading, two masks, blending, keying, interpolation, tracking, reverse, transitions and timing. Physical renderer parity and arbitrary third-party LUTs remain unverified. |
| Mixer, titles and captions | Partial | Tests cover track and master routing, volume, meters, audio seek and mute, importing a voice WAV, subtitle burn-in, typewriter timing and silent sections. No live mic, loopback or device-switching validation. |
| Delivery | Partial | Tests cover queue order, retry, cancellation, cleanup and recovery. Full media decode below. Cross-driver H.264, HEVC, AV1 and accelerated export need device tests. |
| Distribution | Blocked | The [read-only check](https://github.com/kingshadow2010/VClip/actions/runs/52744817492) confirmed the existing Modrinth project, source link and CurseForge catalog. Modrinth approval was false. No write permissions tested. The dependency metadata candidates still require verification. No release has been staged. |

### Reproduce

Use the [matrix](../.github/workflows/candidate.yml) and [client](../.github/workflows/client.yml) for the complete commands and runner setup. Follow these steps on Linux.

1. `bash gradlew --no-daemon -PpackagedTrial -PfreshTrial verifyPackagedClient` in a disposable Xvfb display.
2. `bash gradlew --no-daemon test --tests 'dev.vclip.gui.WorkspaceTest'` with the captured files as VCLIP_STUDIO_SAMPLES.
3. `bash gradlew --no-daemon --dependency-verification strict -PpackagedTrial verifyPackagedClient` with the software benchmark property, then `bash gradlew --no-daemon --dependency-verification strict -I "$RUNNER_TEMP/baseline.gradle" -Pbench -Pbare runClient` for the baseline.
4. `ffprobe -v error -show_entries stream=codec_name,width,height,avg_frame_rate,duration` and full decode using `ffmpeg -v error -xerror -i FILE -map 0:v:0 -map '0:a?' -f null -` for each movie.

Only use the Windows opt-in tests on an isolated, authorized cloud display. Do not include any trial media, credentials, or benchmark drivers in a distribution JAR.

## Matched game trial

| Mode | Frames | Median FPS | 1% low | p50 ms | p95 ms | p99 ms | Worst ms | Java CPU % | System CPU % | Heap MiB |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| bare | 161 | 11.69 | 8.84 | 85.58 | 97.31 | 105.40 | 120.54 | 80.0 | 80.4 | 535 |
| idle | 158 | 11.53 | 8.98 | 86.70 | 97.32 | 107.87 | 111.60 | 77.3 | 77.6 | 484 |
| dashboard | 148 | 11.16 | 5.50 | 89.61 | 111.01 | 144.56 | 204.98 | 78.6 | 79.6 | 491 |
| paused | 160 | 11.60 | 8.10 | 86.22 | 94.86 | 102.17 | 132.13 | 77.9 | 78.2 | 492 |
| preview | 156 | 11.45 | 8.08 | 87.32 | 107.91 | 117.46 | 127.73 | 80.3 | 83.0 | 488 |
| export | 146 | 8.87 | 5.81 | 112.72 | 140.44 | 155.53 | 173.01 | 63.9 | 87.3 | 499 |
| capture | 148 | 11.10 | 3.03 | 90.06 | 103.37 | 111.26 | 531.91 | 76.7 | 79.1 | 497 |
| manual | 186 | 11.11 | 9.10 | 90.03 | 96.66 | 106.32 | 112.51 | 75.1 | 77.7 | 520 |
| live-dashboard | 71 | 10.43 | 7.76 | 95.84 | 119.79 | 127.98 | 128.81 | 76.0 | 78.5 | 426 |
| capture-preview | 143 | 10.40 | 8.65 | 96.17 | 104.21 | 110.86 | 118.74 | 76.3 | 81.2 | 529 |
| capture-export | 142 | 8.48 | 6.67 | 117.89 | 136.20 | 143.68 | 153.14 | 63.1 | 88.6 | 543 |

### Recording at a 30 FPS target

| Mode | Encoded FPS | Held slots | Queue drops | Mean latency ms | Peak sampled queue |
| --- | ---: | ---: | ---: | ---: | ---: |
| capture | 10.61 | 272 | 0 | 103.89 | 0 |
| manual | 11.04 | 324 | 0 | 100.68 | 0 |
| live-dashboard | 10.11 | 149 | 0 | 109.22 | 0 |
| capture-preview | 10.23 | 278 | 0 | 108.66 | 0 |
| capture-export | 8.43 | 368 | 0 | 131.78 | 0 |

Latency measures submission to encoded access unit. A held slot extends the preceding frame. It represents a missed update even when the queue never drops an accepted frame. Sampled queue depth can miss brief peaks.

### FFprobe and decode checks

| File | Video codec | Resolution | Average frame rate | Duration (s) |
| --- | ---: | ---: | ---: | ---: |
| MatchedTrial (1).mp4 | h264 | 1280×720 | 30/1 | 30.000000 |
| MatchedTrial.mp4 | h264 | 1280×720 | 30/1 | 30.000000 |
| VClip-2026-12-30-11-59-45.mp4 | h264 | 1280×720 | 9690/959 | 30.000000 |
| VClip-2026-12-30-12-00-08.mp4 | h264 | 1280×720 | 3540/349 | 4.933000 |
| VClip-2026-12-30-12-03-57.mp4 | h264 | 1280×720 | 1365/124 | 16.533333 |
| VClip-2026-12-30-12-04-36.mp4 | h264 | 1280×720 | 8340/901 | 29.934000 |
| VClip-2026-12-30-12-04-49.mp4 | h264 | 1280×720 | 580/67 | 12.466000 |

The two MatchedTrial files are exports. A fixed export rate cannot recover motion that the capture missed. The remaining files include the 30 and 60 FPS replay targets, a manual take and further replay saves. These are video checks. No audio synchronization claim follows from a silent clip.

### Release decision

The last runner could render only 11.69 FPS at baseline. Replay delivered 10.61 distinct frames per second with 272 held slots against a 30 FPS target. With export running it delivered 8.43. The dashboard's 5.50 FPS low and a 531.91 ms interval during capture warrant further investigation. Zero queue drops do not mean smooth playback. Retest on a cloud host with a working GPU and a baseline comfortably above the capture target. Compare the same scenes, repeat long recordings and measure device audio against visible events before accepting the release.

## Build and runtime evidence

[All 16 matrix jobs](https://github.com/kingshadow2010/VClip/actions/runs/52744817562) passed a clean build, packaged Fabric client launch, opening Studio, JAR metadata validation and checksum verification. Each ran 7 Python tests and reported 104 JUnit cases with 99 passing and 5 skipped. That count includes the 1,000-cut test among the passes. The separate release tooling check passed 4 Node tests. The tag-only game and publication jobs were skipped.

The [1.21.11 game job](https://github.com/kingshadow2010/VClip/actions/runs/52744817490/job/163246787906) exercised F9, F8 and F7 in a disposable world. It also ran the three skipped WorkspaceTest cases with captured media. Home collections, editing in Studio and rotating a copy of a photo passed. The other two skips correspond to the failed Windows capture tests below. Only 1.21.11 had a full in-world trial in this run.

[Download the trial screenshots, logs and media](https://github.com/kingshadow2010/VClip/actions/runs/52744817490/artifacts/18238732777) while the artifact is retained. The Home contact sheet covers 960×600 at GUI scale 1, 1280×720 at 2, 1366×768 at 3, 1920×1080 at 2 and 2560×1440 at 4. The Save clip label fits at all five sizes. The eight dashboard views include the library with Refresh and Open folder legible, plus Recording, Audio, Performance, Storage and two Settings positions. This review used downscaled sheets. Native display sharpness, the full editor interactions and every input state still need review.

### Development downloads

GitHub Actions archives require sign-in and expire. Each download is a **2.0.0-dev.1** build for testing with external FFmpeg and FFprobe. The launch checks do not certify recording or editing on these targets.

| Minecraft | Job | Archive |
| --- | --- | --- |
| 1.21 | [Log](https://github.com/kingshadow2010/VClip/actions/runs/52744817562/job/163246946059) | [JAR and checksum](https://github.com/kingshadow2010/VClip/actions/runs/52744817562/artifacts/18238512095) |
| 1.21.1 | [Log](https://github.com/kingshadow2010/VClip/actions/runs/52744817562/job/163246946224) | [JAR and checksum](https://github.com/kingshadow2010/VClip/actions/runs/52744817562/artifacts/18237284325) |
| 1.21.2 | [Log](https://github.com/kingshadow2010/VClip/actions/runs/52744817562/job/163246946131) | [JAR and checksum](https://github.com/kingshadow2010/VClip/actions/runs/52744817562/artifacts/18238459312) |
| 1.21.3 | [Log](https://github.com/kingshadow2010/VClip/actions/runs/52744817562/job/163246946071) | [JAR and checksum](https://github.com/kingshadow2010/VClip/actions/runs/52744817562/artifacts/18239206155) |
| 1.21.4 | [Log](https://github.com/kingshadow2010/VClip/actions/runs/52744817562/job/163246946130) | [JAR and checksum](https://github.com/kingshadow2010/VClip/actions/runs/52744817562/artifacts/18238023773) |
| 1.21.5 | [Log](https://github.com/kingshadow2010/VClip/actions/runs/52744817562/job/163246946073) | [JAR and checksum](https://github.com/kingshadow2010/VClip/actions/runs/52744817562/artifacts/18238167704) |
| 1.21.6 | [Log](https://github.com/kingshadow2010/VClip/actions/runs/52744817562/job/163246946364) | [JAR and checksum](https://github.com/kingshadow2010/VClip/actions/runs/52744817562/artifacts/18237514545) |
| 1.21.7 | [Log](https://github.com/kingshadow2010/VClip/actions/runs/52744817562/job/163246946159) | [JAR and checksum](https://github.com/kingshadow2010/VClip/actions/runs/52744817562/artifacts/18239061617) |
| 1.21.8 | [Log](https://github.com/kingshadow2010/VClip/actions/runs/52744817562/job/163246946336) | [JAR and checksum](https://github.com/kingshadow2010/VClip/actions/runs/52744817562/artifacts/18239342008) |
| 1.21.9 | [Log](https://github.com/kingshadow2010/VClip/actions/runs/52744817562/job/163246946137) | [JAR and checksum](https://github.com/kingshadow2010/VClip/actions/runs/52744817562/artifacts/18239581326) |
| 1.21.10 | [Log](https://github.com/kingshadow2010/VClip/actions/runs/52744817562/job/163246946176) | [JAR and checksum](https://github.com/kingshadow2010/VClip/actions/runs/52744817562/artifacts/18237769258) |
| 1.21.11 | [Log](https://github.com/kingshadow2010/VClip/actions/runs/52744817562/job/163246946103) | [JAR and checksum](https://github.com/kingshadow2010/VClip/actions/runs/52744817562/artifacts/18239296440) |
| 26.1 | [Log](https://github.com/kingshadow2010/VClip/actions/runs/52744817562/job/163246946150) | [JAR and checksum](https://github.com/kingshadow2010/VClip/actions/runs/52744817562/artifacts/18240085148) |
| 26.2 | [Log](https://github.com/kingshadow2010/VClip/actions/runs/52744817562/job/163246946324) | [JAR and checksum](https://github.com/kingshadow2010/VClip/actions/runs/52744817562/artifacts/18237134370) |
| 26.3 | [Log](https://github.com/kingshadow2010/VClip/actions/runs/52744817562/job/163246945726) | [JAR and checksum](https://github.com/kingshadow2010/VClip/actions/runs/52744817562/artifacts/18237898243) |
| 26.4 | [Log](https://github.com/kingshadow2010/VClip/actions/runs/52744817562/job/163246946221) | [JAR and checksum](https://github.com/kingshadow2010/VClip/actions/runs/52744817562/artifacts/18238038694) |
