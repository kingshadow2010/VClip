# Studio 2.0 integration review

**Decision — keep Studio on the development branch.** Minecraft recorded usable media in the isolated world, but a smooth 30 captured frames per second, hardware stability under contention, feature coverage and the long-session acceptance gate are still open. This report supersedes claims about these changes in earlier previews. It does not certify a release.

## Scope and recovery

The audited base was `c0f6cad53b02df2796ae6afd19258aa53e56f82b` on `studio/2.0`. At audit it was 39 commits ahead of `origin/main`, changing 106 files (+8,892 / −311). The starting worktree was clean. The merge base and remote stable commit were `19802d4c644aeb3d5fc792f5c7798b2a7d748e37`. The remote branch `backup/main-pre-studio-19802d4` preserves this commit. No integration commit, rewrite, tag, public release or replacement of release artifacts. Use the Git history of this report to find the reviewed branch tip.

Reviewed the phase 2 and Studio verification reports against the recording, UI, editor, storage, build and test sources. Key changes since audit include a bounded recording tap, capture and render telemetry, timeline indexing and large-project tests, a serialized export queue, retimed interpolation, a mixer, captions, mask translation, local audio imports, voice takes and inline compounds. See the [Studio guide](Studio-guide.md) for the operating procedures and constraints.

## Acceptance matrix

Complete refers to the specific check in that row. Partial includes narrower implementations. Unverified means there is no adequate runtime evidence for the stated case. Blocked identifies an unmet integration gate. A decoded synthetic test does not certify that a Minecraft control works.

| Capability | State | Evidence and remaining work |
|---|---|---|
| Minecraft replay and bounded capture | Partial | A real world produced a decodable 30 s replay. Pooled readback, bounded frame queue, delayed slot accounting and IDR-based snapshots. World startup and sustained target cadence remain open. |
| Recorder across Studio | Complete for sampled interval | Same live session and advancing submission count across Home, manual take and editor preview. A preference allows explicit suppression. |
| Manual take | Partial | Home starts and stops a tap on the active encoder. A 17 s request produced 16.4 s after keyframe alignment. Test extended takes with sound, interrupted file writes, shutdown, storage exhaustion and device changes. |
| Recovery and fallback | Partial | Watchdog tests exercise accounting. Packaged QSV stalled and switched to software. Recording failed later during concurrent export under memory pressure in an earlier trial. The guarded retest completed the export with replay active but missed target cadence. |
| Windows desktop | Unverified | Opt-in only. No whole-display test in this pass. Keep Minecraft as the default. |
| Capture audio and sync | Partial | Local audio, device and mixing paths exist. Tests use deterministic sources. Live microphone, system mix, unavailable-device paths and long-run drift are unverified. |
| Keybinds and restart | Partial | Packaged client exercised F7, F8 and F9 through Minecraft KeyMapping.click. Physical F7, F8 and F9, conflicts, rebindings and restart still need input tests. |
| Screenshot capture and editor | Partial | F9 created a real image. The workspace test rotated that image, undid, redid, saved a project and verified every exported pixel. The packaged client repeated this workflow with a matching pixel hash. More tools and file formats need in-game coverage. |
| Dashboard, settings and media library | Partial | Config, favorites, library controls, search, navigation and responsive layouts have code and focused tests. Inspected real Home and editor frames. Exhaustive keyboard, focus, hover, resize, all pages and GUI scale combinations remain. |
| Timeline and project history | Partial | Existing 32 lanes, blade, ripple, slip, roll, slide, snap, markers, grouping, locking, multi-selection, undo and recovery retained. Ordered interval validation, indexed source resolution and removal of the 256-cut ceiling. No claim of interactive performance for 1,000 simultaneous effects. |
| Large sequential edits | Complete for fixture | 100, 256, 500 and 1,000 one-frame edits exercised persistence, history, recovery, near-end playback, cancellation and delivery. Rendering uses bounded batches. Long mixed-codec productions remain unverified. |
| Motion and grading | Partial | Existing keyframe, curve, speed ramp, reverse, freeze, transition, LUT, color, transform and effect paths. Decoded checks cover representative results. Exhaustive permutations and device playback remain open. |
| Slow motion | Partial | Motion-compensated FFmpeg minterpolate, blend or repeat, with capability fallback. Decoded intermediate frames differ. Paused single-frame seek uses a source sample. No guarantee of real-time motion compensation. |
| Mask tracking and compositing | Partial | Forward/backward patch translation in short decode windows with progress, cancellation and editable persisted keys. Translation fixture tested. Two masks with separate feather/invert and position/size animation, intersect, union, subtraction, keying and layers. Tracking targets the first mask only. Robust scale/rotation tracking and occlusion recovery are missing. |
| Audio workspace | Partial | Per-track gain, pan, mute, solo, bypass, master gain and post-limit preview meters. Clip sound effects, waveforms and fades retained. Per-strip peaks tested on decoded PCM. Physical playback, submix bus routing and calibrated monitoring remain open. |
| Audio files and voice-over | Partial | Local project audio imports, explicit device selection, level display, playhead placement and checkpointed WAV. Automated timeline checks use a WAV fixture. No live microphone opened for testing. |
| Titles and captions | Partial | Editable timed text, layers, styling, background, fades, transform keys, split/merge, SRT and burn-in. No speech transcription. Reusable presets and typewriter timing now have a decoded seek vs export check. |
| Compound sequences | Partial | One inline level with child editing in local time, shared parent lanes, history and round-trip audio test. No recursive references, independent nested buses or arbitrary sequence graph. |
| Project organization | Partial | Saved cuts, backups, recovery, missing-source and proxy paths. Session proxies are not a persistent relink database. Full migration, relink, external file changes and cross-computer fonts need wider testing. |
| Export queue | Partial | One running snapshot, eight waiting, per-session history, reorder, cancel, retry, progress, output naming and collision protection. Queue does not survive restart. Test live shutdown under disk pressure. |
| Export codecs | Partial | Real H.264 MP4 and decoded fixtures. HEVC, AV1, 4K/120, all acceleration fallbacks, unsupported builds, missing FFmpeg/FFprobe and optional Rubber Band need target-machine coverage. |
| Performance, cleanup, compatibility | Blocked | No long-session soak, comparable unloaded A/B set, integrated branch smoke test or new mod combination matrix. Intel QSV, Windows, OpenGL and Java 21 in the development client do not establish VulkanMod, Sodium, Iris, Lithium, ImmediatelyFast or other GPU support. |
| Integration | Blocked | Leave main and public platforms unchanged until these gates pass. Re-fetch, compare and merge normally, build and retest that merge, then push and verify the remote commit. |

## Timing method

Isolated `run/bench` singleplayer world, yaw 45°, pitch 10°, render distance 4, simulation 5, cap 120, VSync disabled, 20 s warm-up. The no-VClip comparison is Fabric plus the measurement harness, not untouched vanilla. The player is stationary. The workload and client settings are shared but background CPU contention varied, including another running game. The starting row is encoder startup **after** world load. It cannot be substituted for a measured world join with recording enabled.

Median FPS is the reciprocal of median frame interval. 1% low is the reciprocal of the mean of the slowest ceil(1%) intervals. CPU and memory are periodic samples. Java CPU excludes external FFmpeg workers. GPU is the busiest sampled Windows engine for the Java PID, not whole-device utilization. Peaks are sampled, not high-water marks. Reproduce the tables with `python src/bench/report.py gpu.log trial.log` using matching timestamped counter samples. Differences between runs include changes in system load and scene content.

### Baseline

| Scenario | Frames | Median FPS | 1% low | Frame ms p50 / p95 / p99 / max | Java CPU % | System CPU % | GPU engine % | Heap MiB median / peak | Working set MiB median / peak |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| bare | 976 | 100.49 | 7.96 | 9.95 / 37.24 / 80.14 / 237.05 | 39.0 | 100.0 | 39.0 | 418.0 / 502.0 | 1162.5 / 1166.0 |
| idle | 1279 | 112.62 | 11.51 | 8.88 / 21.82 / 41.99 / 466.87 | 37.3 | 68.9 | 59.8 | 435.0 / 492.0 | 1267.0 / 1275.0 |
| dashboard | 773 | 103.06 | 5.43 | 9.70 / 40.70 / 139.66 / 262.43 | 41.5 | 97.5 | 44.3 | 434.0 / 539.0 | 1310.0 / 1314.0 |
| paused | 1398 | 116.28 | 17.54 | 8.60 / 16.27 / 38.38 / 166.67 | 38.4 | 67.8 | 66.5 | 431.0 / 556.0 | 1352.0 / 1352.0 |
| preview | 1253 | 110.78 | 18.86 | 9.03 / 25.64 / 44.81 / 72.81 | 39.2 | 72.1 | 70.3 | 484.0 / 607.0 | 1396.0 / 1418.0 |
| export | 1728 | 116.06 | 14.59 | 8.62 / 28.45 / 48.95 / 121.03 | 38.1 | 93.2 | 47.6 | 487.0 / 631.0 | 1417.0 / 1418.0 |
| starting | 586 | 94.90 | 12.93 | 10.54 / 29.78 / 51.51 / 101.34 | 36.3 | 97.9 | 31.6 | 461.0 / 550.0 | 1421.0 / 1424.0 |
| capture | 1388 | 115.56 | 17.64 | 8.65 / 19.15 / 43.15 / 93.36 | 33.6 | 67.4 | 34.7 | 472.0 / 611.0 | 1407.0 / 1426.0 |
| capture-preview | 1253 | 110.80 | 16.20 | 9.03 / 22.62 / 47.37 / 103.35 | 37.0 | 72.1 | 50.9 | 494.0 / 636.0 | 1435.0 / 1467.0 |
| capture-export | 1930 | 110.86 | 16.07 | 9.02 / 27.05 / 48.73 / 118.34 | 32.8 | 96.2 | 46.5 | 545.5 / 678.0 | 1483.5 / 1485.0 |
| saving | 74 | 45.90 | 8.35 | 21.79 / 59.13 / 86.11 / 119.80 | 31.7 | 100.0 | 37.7 | 641.0 / 666.0 | 1483.0 / 1483.0 |

The 5.89 FPS 1% low in the earlier report was reproducible in severity (5.43 here). The first instrumented Home draw spent 1,286 ms in Java2D, 80 ms copying and swapping channels and 12 ms uploading. These events include work during screen transitions, some outside the frame window. They are independent timings and cannot be added to a row's maximum. Baseline QSV counters at the first checkpoint showed 119 submissions, 118 outputs, 77 held slots and 64 drops. Drops stayed at 64 through the capture, preview and export phases.

### Intermediate run with concurrent load

| Scenario | Frames | Median FPS | 1% low | Frame ms p50 / p95 / p99 / max | Java CPU % | System CPU % | GPU engine % | Heap MiB median / peak | Working set MiB median / peak |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| idle | 48 | 9.42 | 0.37 | 106.13 / 956.79 / 1414.37 / 2667.78 | 35.0 | 100.0 | 1.1 | 415.0 / 490.0 | 1088.5 / 1110.0 |
| dashboard | 79 | 12.15 | 0.76 | 82.32 / 581.22 / 1052.66 / 1320.10 | 28.9 | 100.0 | 1.9 | 440.5 / 538.0 | 1137.0 / 1137.0 |
| paused | 304 | 51.85 | 1.69 | 19.29 / 153.38 / 295.82 / 1082.60 | 28.2 | 100.0 | 9.9 | 444.0 / 536.0 | 1147.0 / 1149.0 |
| preview | 80 | 12.40 | 0.81 | 80.67 / 627.68 / 962.42 / 1231.58 | 17.8 | 100.0 | 2.7 | 501.0 / 598.0 | 1193.0 / 1198.0 |

The first attempted rerun failed with stale benchmark classes. A subsequent launch reached the world but exceeded the scenario deadline at stage 6 while waiting for the export with recording off. This is a failed run, not a timing for a completed export.

### Updated recording trial before asynchronous first paint

| Scenario | Frames | Median FPS | 1% low | Frame ms p50 / p95 / p99 / max | Java CPU % | System CPU % | GPU engine % | Heap MiB median / peak | Working set MiB median / peak |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| idle | 626 | 94.44 | 3.10 | 10.59 / 72.47 / 187.91 / 534.18 | 35.8 | 100.0 | 17.7 | 433.0 / 508.0 | 1106.0 / 1116.0 |
| dashboard | 673 | 113.39 | 2.21 | 8.82 / 50.68 / 280.48 / 1242.13 | 43.6 | 100.0 | 33.9 | 414.5 / 526.0 | 1161.5 / 1170.0 |
| starting | 505 | 111.25 | 2.86 | 8.99 / 34.17 / 83.39 / 945.08 | 26.0 | 100.0 | 21.6 | 411.0 / 491.0 | 1169.0 / 1176.0 |
| capture | 1309 | 114.30 | 13.85 | 8.75 / 21.88 / 50.22 / 115.13 | 32.1 | 100.0 | 28.5 | 455.0 / 543.0 | 1157.0 / 1176.0 |
| manual | 1564 | 114.91 | 12.69 | 8.70 / 22.79 / 48.06 / 196.20 | 29.0 | 100.0 | 29.2 | 453.0 / 523.0 | 1203.5 / 1204.0 |
| finalizing | 55 | 57.76 | 14.96 | 17.31 / 39.96 / 56.11 / 66.85 | 26.0 | 100.0 | 19.8 | 531.0 / 537.0 | 1204.0 / 1204.0 |
| live-dashboard | 594 | 118.07 | 13.16 | 8.47 / 29.38 / 58.04 / 102.42 | 35.5 | 84.5 | 46.5 | 437.0 / 572.0 | 1233.0 / 1233.0 |
| capture-preview | 897 | 106.67 | 5.53 | 9.37 / 37.59 / 104.72 / 468.48 | 36.8 | 99.2 | 38.5 | 501.0 / 618.0 | 1271.0 / 1274.0 |
| saving | 142 | 115.32 | 9.90 | 8.67 / 39.75 / 79.31 / 110.92 | 31.7 | 91.4 | 49.4 | 382.5 / 390.0 | 1300.0 / 1300.0 |

The first draw took 335 ms to paint, 39 ms to copy and 2 ms to upload. That is only part of the worst 1,242 ms interval. The second opening spent approximately 50 ms painting. This motivated handing off first paint and channel conversion while leaving texture operations and interaction on the game thread.

| Phase | Encoder | Output FPS | Held slots | Drops | Mean latency ms | Peak sampled queue |
|---|---|---:|---:|---:|---:|---:|
| Replay | h264_qsv | 28.42 | 22 | 0 | 49.17 | 0 |
| Manual | h264_qsv | 28.41 | 27 | 0 | 52.96 | 0 |
| Home | h264_qsv | 28.21 | 15 | 0 | 57.90 | 0 |
| Preview | h264_qsv | 23.71 | 85 | 0 | 83.51 | 0 |

A held slot means a previous picture remains on screen because no new picture was available at that instant. It is not an extra encoded frame. Drops count discarded inputs separately. Latency measures submission through encoded access unit, not full display latency. Queue maxima are sampled at ticks and can miss short bursts. Manual and Home intervals end at the next checkpoint, so Home includes finalization. Live audio was off. No A/V drift measurement can be inferred from these video files.

### Remapped production client

The offline attempt lacked the intermediary game artifact. The next run loaded the mod but ran out of memory during resource loading. The third attempt used the remapped JAR and a separate test driver on Java 21, Fabric Loader 0.20.1 and Minecraft 1.21.11. The client used a 960 MiB maximum heap, serial GC and four visible processors. Gradle had a 512 MiB heap. Another game was running. The samples included approximately 150 MiB of available physical memory and 309 MiB of available commit. Treat this as an overload test. It is unsuitable for estimating an unloaded user's FPS.

| Scenario | Frames | Median FPS | 1% low | Frame ms p50 / p95 / p99 / max | Java CPU % | System CPU % | GPU engine % | Heap MiB median / peak | Working set MiB median / peak |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|
 | idle | 456 | 63.78 | 2.71 | 15.68 / 103.46 / 250.74 / 504.81 | 21.0 | 100.0 | 13.8 | 380.0 / 471.0 | 908.0 / 957.0 |
 | dashboard | 228 | 45.14 | 1.63 | 22.16 / 270.32 / 546.49 / 622.93 | 16.5 | 100.0 | 21.3 | 406.0 / 478.0 | 886.0 / 895.0 |
 | paused | 505 | 75.12 | 3.10 | 13.31 / 68.84 / 178.76 / 629.27 | 19.7 | 100.0 | 35.1 | 406.0 / 482.0 | 869.0 / 901.0 |
 | preview | 368 | 65.83 | 1.31 | 15.19 / 132.44 / 280.50 / 1508.53 | 19.0 | 100.0 | 25.2 | 401.0 / 489.0 | 659.0 / 664.0 |
 | export | 3294 | 91.77 | 0.44 | 10.90 / 105.14 / 566.42 / 17558.59 | 11.7 | 100.0 | 18.0 | 417.0 / 514.0 | 447.5 / 649.0 |
 | starting | 272 | 81.93 | 1.13 | 12.21 / 69.37 / 279.31 / 1428.96 | 14.6 | 100.0 | 21.2 | 386.0 / 433.0 | 484.0 / 487.0 |
 | capture | 949 | 103.86 | 3.06 | 9.63 / 36.16 / 68.10 / 2185.41 | 25.5 | 94.9 | 33.2 | 421.0 / 508.0 | 502.0 / 504.0 |
 | manual | 392 | 59.45 | 0.92 | 16.82 / 95.99 / 561.14 / 1830.42 | 12.2 | 100.0 | 11.9 | 431.0 / 520.0 | 507.5 / 518.0 |
 | finalizing | 40 | 30.60 | 0.66 | 32.68 / 657.71 / 810.48 / 1521.22 | 5.8 | 100.0 | n/a | 453.0 / 463.0 | n/a / n/a |
 | live-dashboard | 130 | 32.54 | 1.93 | 30.73 / 163.01 / 256.80 / 698.07 | 13.8 | 100.0 | 12.8 | 491.0 / 526.0 | 553.0 / 555.0 |
 | capture-preview | 544 | 73.47 | 3.21 | 13.61 / 76.97 / 180.44 / 586.82 | 20.5 | 100.0 | 23.6 | 436.0 / 536.0 | 576.0 / 584.0 |

The first Home opening spent 1,109 ms preparing on a worker and 106 ms allocating and uploading on the game thread. The second took 991 ms and 12 ms respectively. Repeated draws still spent up to 356 ms on the game thread. The severe tail latency is unresolved. Subsequent changes give the passive Home screen a single asynchronous painter with one waiting slot, defer initial input until the corresponding pixels are ready, and keep texture ownership on the game thread. Interaction, editor drawing and resizes still need profiling.

QSV passed the probe and stalled after two frames. The watchdog detected the stalled input at 16:12:58. A new libx264 process started at 16:12:59 and delivered its first frame at 16:13:00 with the same 1280 × 720, 30 FPS and 5,000 kbps targets.

| Phase | Encoder | Output FPS | Held slots | Drops | Mean latency ms | Peak sampled queue |
|---|---|---:|---:|---:|---:|---:|
| Replay | libx264 | 22.26 | 53 | 4 | 53.89 | 2 |
| Manual | libx264 | 13.68 | 349 | 0 | 101.62 | 0 |
| Home | libx264 | 11.24 | 219 | 0 | 116.72 | 0 |
| Preview | libx264 | 19.63 | 151 | 0 | 65.84 | 0 |

**The run failed.** QSV output allocation failed during concurrent export and delivery fell back to the CPU. At 16:15:09 the live encoder reported a memory allocation failure after 2,747 frames and 1,151 held slots. The export finished at 16:15:35 but the driver correctly failed the trial because replay had been interrupted. The subsequent Windows commit guard checks before starting a job, before each encode attempt and periodically during encoding. It cannot guarantee memory availability between samples or handle all driver failures.

### Local media evidence

The recordings remain local in the isolated benchmark instance. Checked the streams using `ffprobe -v error -show_streams -of json FILE` or its selected stream fields, then fully decoded with `ffmpeg -v error -nostdin -xerror -threads 1 -i FILE -f null -`. All rows below have decode exit code 0. Variable frame counts and longer holds are visible in the recordings. There is no audio stream in these captures. The first count excludes packets flagged for discard by FFprobe. The second includes the lead-in needed to start decoding at a keyframe.

| File relative to run/bench | Seconds | Visible / stored frames | Source |
|---|---:|---:|---|
| clips/VClip-2026-12-28-15-50-52.mp4 | 16.4 | 466 / 466 | Manual, QSV |
| clips/VClip-2026-12-28-15-51-14.mp4 | 30 | 798 / 822 | Replay, QSV |
| vclip/exports/MatchedTrial (3).mp4 | 30 | 900 / 900 | Editor |
| clips/VClip-2026-12-28-16-13-37.mp4 | 14.2 | 206 / 206 | Manual, software fallback |
| vclip/exports/MatchedTrial (4).mp4 | 30 | 900 / 900 | Packaged editor |
| vclip/exports/MatchedTrial (5).mp4 | 30 | 900 / 900 | Packaged concurrent export |

Inspected Minecraft captures under `run/bench/screenshots` including `phase2-1280-1798453259038.png` (Home), `phase2-1920-1798453281098.png` (editor) and `phase2-1280-1798454624269.png` (live software fallback). The sampled layouts fit. The generic clip badge motivated storing the capture kind in creation receipts. These screenshots predate that fix.

### Commands and test results

Use the Gradle wrapper with `--max-workers=1`, a Java 21 game runtime and a compatible Gradle JVM. The Windows run used JDK 25 for Gradle and `-Dorg.gradle.jvmargs=-Xmx512m -XX:+UseSerialGC -Dfile.encoding=UTF-8`. Set `VCLIP_TEST_FFMPEG` and `VCLIP_EDIT_FFMPEG` to the installed FFmpeg binary, `VCLIP_STUDIO_SAMPLES` to the local benchmark instance, and `VCLIP_TEST_WINDOW=1` for the isolated window fixture. Whole-display capture stays disabled.

* `gradlew.bat runClient -Pbench -Pmatched -PcapturePass --max-workers=2` completed the shorter QSV capture run. It omits the export phases.
* `gradlew.bat verifyPackagedClient -PpackagedTrial --max-workers=1` produced the failed production-client run above, at code revision 8544e9c with driver 8b817e4.
* Earlier builds included 85 tests with 82 passes, two skips and one stale workspace click coordinate, then 88 tests with 85 passes, two skips and an x264 allocation failure in the high-rate UHD test. The click coordinates were fixed. A specific x264 allocation error now permits one shorter-lookahead retry with the same output profile. Success in a later run alone does not prove this fallback ran.
* `gradlew.bat clean build --max-workers=1` at 9003be4 completed in 13m 33s. JUnit XML recorded **91 tests, 90 passed, 1 skipped, 0 failed**. The isolated Swing window capture, UHD animation, timed titles, captions and thousand-edit test passed. The whole-display test `WindowCaptureTest.displayToReplay(Path)` was deliberately disabled to avoid capturing the private desktop. This run preceded the commit-budget guard, subsequent Home refresh work and second mask.

### Packaged follow-up at 0129b3d

An older workspace click assertion selected the wrong control after the second mask was added. The short-window layout now retains the selector and omits the redundant list. The updated test also changes and undoes mask B. The focused run passed all 23 tests in 2m 47s.

```text
gradlew.bat assemble test --tests '*HomeRefreshTest' --tests '*MovieTest.pressureRefusesExportThenRetrySucceeds' --tests '*MovieTest.typewriterSeekMatchesBurnIn' --tests '*MovieTest.subtitleRoundTripAndBurnIn' --tests '*TimeMapTest.*' --tests '*WorkspaceTest.*' --max-workers=1 --tests '*MovieTest.twoMaskCoverageSurvivesReopenSeekAndBurnIn' --tests '*StudioTest' mapTrialDriver -PpackagedTrial
gradlew.bat verifyPackagedClient -PpackagedTrial -PcapturePass --max-workers=1
```

The remapped development JAR (1,785,357 bytes, SHA-256 `ce7ba8e8a41493ba6938f890731386d8024769fb3fb35d192ca43a85e6867b13`) passed ZIP checks. The trial driver and FFmpeg executables were absent from the mod. The isolated Minecraft 1.21.11 client on Java 21 and Fabric Loader 0.20.1 finished in 4m 45s including launch and Gradle. This short pass excludes concurrent export. The host was running another game and often at 100% CPU. This is contention evidence, unsuitable for attributing a change in total game FPS to VClip alone.

| Scenario | Frames | Median FPS | 1% low | Frame ms p50 / p95 / p99 / max | Java CPU % | System CPU % | GPU engine % | Heap MiB median / peak | Working set MiB median / peak |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| idle | 102 | 19.08 | 0.73 | 52.42 / 529.22 / 701.12 / 1904.98 | 18.1 | 100.0 | 2.9 | 358.5 / 444.0 | 876.0 / 882.0 |
| dashboard | 47 | 13.26 | 0.45 | 75.44 / 1472.47 / 2078.38 / 2213.25 | 11.7 | 100.0 | 0.5 | 378.0 / 479.0 | 910.0 / 911.0 |
| starting | 177 | 40.63 | 2.72 | 24.61 / 148.41 / 249.62 / 424.98 | 19.8 | 100.0 | 11.9 | 398.0 / 472.0 | 911.0 / 912.0 |
| capture | 946 | 88.85 | 12.59 | 11.25 / 33.24 / 60.04 / 131.01 | 28.4 | 94.5 | 36.1 | 400.0 / 463.0 | 741.0 / 913.0 |
| manual | 785 | 72.39 | 2.40 | 13.81 / 42.17 / 75.06 / 2611.76 | 28.4 | 100.0 | 15.1 | 393.0 / 497.0 | 839.0 / 854.0 |
| finalizing | 86 | 61.33 | 7.36 | 16.31 / 59.70 / 76.53 / 135.90 | 19.1 | 100.0 | 14.2 | 463.5 / 469.0 | 855.0 / 855.0 |
| live-dashboard | 245 | 49.78 | 3.87 | 20.09 / 69.01 / 145.90 / 353.43 | 25.0 | 100.0 | 46.5 | 494.0 / 536.0 | 883.0 / 902.0 |
| capture-preview | 182 | 32.94 | 0.95 | 30.36 / 296.40 / 707.57 / 1249.76 | 12.0 | 100.0 | 3.1 | 428.0 / 531.0 | 921.0 / 938.0 |
| saving | 69 | 46.31 | 10.69 | 21.60 / 61.03 / 63.93 / 93.53 | 25.2 | 96.9 | 36.9 | 466.0 / 473.0 | 940.0 / 942.0 |

| QSV 720p30 window | Encoded FPS | Held slots | Drops | Encode latency ms | Peak queue |
|---|---:|---:|---:|---:|---:|
| Capture | 19.52 | 146 | 123 | 445.57 | 2 |
| Manual | 23.23 | 116 | 0 | 82.54 | 0 |
| Home | 16.88 | 112 | 45 | 363.96 | 2 |
| Playback | 6.21 | 327 | 28 | 479.91 | 2 |

The first Home frame took 2,213 ms from dispatch to readiness and 47.6 ms of foreground texture work. The second took 136 ms and 32.9 ms respectively. Readiness includes scheduling. The high CPU load also affected the idle window. Even with the Home rendering work offloaded, the 1% lows and capture cadence fail the acceptance target.

FFprobe identified H.264, 1280×720 and no audio streams in these local files under `run/bench/clips`. FFmpeg decoded every file to the null muxer with `-xerror` and exit code 0. The stream durations and frame counts differ from a constant 30 FPS stream.

| File | Operation | Seconds | Visible / stored frames |
|---|---|---:|---:|
| VClip-2026-12-29-10-16-07.mp4 | Manual | 16.833333 | 393 / 393 |
| VClip-2026-12-29-10-16-29.mp4 | Replay | 30.000000 | 452 / 460 |
| VClip-2026-12-29-10-16-42.mp4 | F8 after timer reset | 13.466667 | 185 / 195 |

F9 produced `VClip-2026-12-29-10-16-40.png` in the media library. These are simulated Minecraft key map clicks. The trial never used desktop input. Local Minecraft screenshots inspected under `run/bench/screenshots` include `phase2-1280-1798519574252.png` (Recording badge), `phase2-1280-1798519590301.png` (editor), `phase2-960-1798519605517.png` (scale 1), `phase2-1280-1798519609633.png` (2), `phase2-1366-1798519613817.png` (3), `phase2-1920-1798519617912.png` (2) and `phase2-2560-1798519622530.png` (4). The smaller Home view scrolls and its transient save toast can cover bottom details. The wide view fits expanded content. Captures and recordings remain local.

### Mixer instrumentation at 20c7a7b

`gradlew.bat assemble test --tests '*MovieTest.timedStripMeters*' --tests '*MovieTest.audioSeekAndMute' --tests '*MovieTest.silentBatches*' --tests '*WorkspaceTest.editInStudio' --max-workers=1` passed all four selected tests. The FFmpeg stereo fixture exercises time-aligned post-fader track peaks, seek, gain and mute and compares the resulting PCM byte for byte. The preview reads the strip data from a bounded history against the output playback cursor. Live listening on physical devices remains outstanding.

### Retained editor playback at fc9157f

* `gradlew.bat build --max-workers=1` at 20c7a7b took 6m 59s. JUnit counted **96 tests, 95 passed, 1 skipped, 0 failed**. The skip was the whole-desktop test described above. This run includes both masks, memory pressure and track meters.
* `gradlew.bat assemble test --tests '*PlaybackClockTest' --tests '*WorkspaceTest.*' --tests '*HomeRefreshTest' mapTrialDriver -PpackagedTrial --max-workers=1` passed five focused tests in 1m 7s after the clock change. The clock test checks raster reuse, opaque pixels and invalidation at five screen sizes. The remapped development JAR has 171 entries, 1,794,681 bytes, SHA-256 `545c7d7b50ab1b8dc2f2fac619639068d12b39e9c3b93456701580026b6ee922`. ZIP integrity, metadata and exclusion of test drivers and external executables passed.
* `gradlew.bat verifyPackagedClient -PpackagedTrial -PcapturePass --max-workers=1` completed in 3m 23s. Replay survived manual capture, Home and preview. Measured in the same test instance with less background CPU contention than the preceding trial.

| Scenario | Frames | Median FPS | 1% low | Frame ms p50 / p95 / p99 / max | Java CPU % | System CPU % | GPU engine % | Heap MiB median / peak | Working set MiB median / peak |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| idle | 1507 | 118.25 | 21.81 | 8.46 / 13.71 / 30.98 / 86.16 | 23.4 | 54.9 | 40.4 | 348.0 / 461.0 | 1218.0 / 1225.0 |
| dashboard | 1199 | 113.02 | 14.06 | 8.85 / 29.26 / 50.51 / 93.49 | 34.4 | 96.3 | 45.5 | 403.0 / 464.0 | 1250.0 / 1262.0 |
| starting | 555 | 105.37 | 9.03 | 9.49 / 36.36 / 64.27 / 177.45 | 27.3 | 97.5 | 26.9 | 384.5 / 481.0 | 1271.0 / 1273.0 |
| capture | 1514 | 118.15 | 23.21 | 8.46 / 13.33 / 34.27 / 74.01 | 35.0 | 84.3 | 29.8 | 412.0 / 520.0 | 1289.0 / 1336.0 |
| manual | 1797 | 118.29 | 14.73 | 8.45 / 12.78 / 38.48 / 195.96 | 37.8 | 89.4 | 29.9 | 465.0 / 530.0 | 1338.5 / 1353.0 |
| finalizing | 316 | 109.17 | 8.90 | 9.16 / 43.16 / 95.29 / 141.53 | 80.3 | 100.0 | 21.1 | 497.0 / 562.0 | 1379.5 / 1384.0 |
| live-dashboard | 768 | 117.79 | 24.44 | 8.49 / 13.34 / 16.61 / 49.68 | 45.3 | 100.0 | 46.9 | 437.0 / 489.0 | 1419.0 / 1420.0 |
| capture-preview | 1493 | 118.03 | 23.03 | 8.47 / 13.09 / 33.76 / 48.58 | 42.9 | 100.0 | 47.0 | 487.0 / 563.0 | 1442.0 / 1452.0 |
| saving | 356 | 118.94 | 26.21 | 8.41 / 13.11 / 18.28 / 45.51 | 39.0 | 100.0 | 43.1 | 400.0 / 417.0 | 1460.0 / 1460.0 |

| QSV 720p30 window | Encoded FPS | Held slots | Drops | Encode latency ms | Peak queue |
|---|---:|---:|---:|---:|---:|
| Capture | 29.17 | 37 | 4 | 66.32 | 2 |
| Manual | 27.15 | 18 | 16 | 75.11 | 2 |
| Home including finalization | 23.34 | 107 | 65 | 210.37 | 2 |
| Playback | 26.56 | 49 | 38 | 171.05 | 2 |

Home dispatch to ready was 322.8 ms cold and 66.2 ms warm. Foreground installation cost 31.4 and 8.7 ms. The playback path can now retain the editor surface while the monitor, timecode and playhead change. Across the two 14-second recording-plus-preview windows the count of **logged** full editor draws fell from 25 to 1. Their cumulative paint, conversion and upload time was 1,799 ms and 31 ms. Only first draws and draws above 20 ms are logged. These observations do not isolate the effect of the code change from the change in host load.

Reviewed `phase2-1280-1798520494040.png` (Home with the manual take) and `phase2-1280-1798520508050.png` (playing at 00:13.125, 30 s duration, head at x=581). All five scale screenshots were also captured. The inspected timecode matches the logged 1,575,000 project ticks. No live audio was requested.

| Local MP4 | Operation | Seconds | Visible / stored frames | FFmpeg full decode |
|---|---|---:|---:|---|
| VClip-2026-12-29-10-31-26.mp4 | Manual | 14.866667 | 437 / 437 | Passed |
| VClip-2026-12-29-10-31-51.mp4 | Replay | 30.000000 | 734 / 755 | Passed |
| VClip-2026-12-29-10-32-02.mp4 | F8 after timer reset | 13.833333 | 373 / 378 | Passed |

FFprobe reported H.264, 1280×720 for all three. FFmpeg decoded 29.39, 24.47 and 26.96 visible frames per second respectively. Replay saves include a lead-in from a keyframe. FFprobe showed 21 and 5 samples marked for discard in the two replays. Dividing the stored sample count by playback duration overstates the frame rate. The full replay averaged 24.47 FPS. This remains below the requested 30, despite the game showing a median above 117 FPS in those windows. The counters are window deltas, while file boundaries follow keyframes and saved ranges.

Run `python src/bench/verify_outputs.py packaged5.log --capture-only --skip-photo` with FFmpeg and FFprobe on PATH or pass explicit paths with `--ffmpeg` and `--ffprobe`. The check requires three distinct recordings, verifies the replay duration and compares decoded frame counts with non-discard video packets. Omit `--skip-photo` on trials that include the photo workflow and omit `--capture-only` on full trials. The default checks both movies and compares RGB hashes of the rotated capture and exported PNG.

### Concurrent export retest

The full packaged run (`packaged6.log`, same production code, extended test driver) **failed** before the recording-plus-export stage. System CPU was saturated even during idle. These timings are evidence of contention, not a controlled before/after comparison. The export window was incomplete.

| Scenario | Frames | Median FPS | 1% low | Frame ms p50 / p95 / p99 / max | Java CPU % | System CPU % | GPU engine % | Heap MiB median / peak | Working set MiB median / peak |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| idle | 175 | 26.55 | 1.61 | 37.66 / 307.90 / 491.02 / 716.45 | 14.7 | 100.0 | 4.4 | 418.5 / 472.0 | 1157.0 / 1159.0 |
| dashboard | 237 | 40.78 | 1.38 | 24.52 / 207.43 / 433.12 / 1183.19 | 18.3 | 100.0 | 14.8 | 366.5 / 433.0 | 1152.5 / 1186.0 |
| paused | 137 | 22.58 | 0.54 | 44.28 / 228.95 / 898.81 / 1941.26 | 9.4 | 100.0 | 9.3 | 363.0 / 474.0 | 1145.0 / 1152.0 |
| preview | 140 | 16.97 | 1.39 | 58.93 / 360.97 / 527.13 / 750.30 | 16.5 | 100.0 | 7.4 | 428.0 / 488.0 | 1050.0 / 1059.0 |

At 10:39:00 Windows refused to remove a .part file still held open during export cleanup. That exception replaced the original error. The benchmark deliberately throws on a failed export, causing a test-client crash. The Studio worker had reported failure, not success. The original reason for the export failure cannot be established from this log. No completed MP4 from this attempt was counted. No unrelated game processes were stopped.

The subsequent fix scopes the writer and temporary file separately. It waits for process termination on the worker, prevents unsafe fallback after a teardown failure, retries temporary sharing violations for a bounded period, and retains the original failure with cleanup exceptions attached. No folder sweeps or deletion of older partials. The same concurrent in-game scenario still needs to pass on the revised build.

### Export cleanup and photo workflow at 8b2c003

The writer changes are in `315858c`. The shared photo trial and visible-frame verifier are in `8b2c003`. With another game active and limited memory available, the focused run used the existing project classes and cached libraries, Java 21 javac, and JUnit Platform 1.11.4's Launcher API, one active processor and a 144 MiB test heap. The equivalent Gradle selection is below.

```powershell
.\gradlew.bat test --max-workers=1 --tests '*ExportFileTest' --tests '*WorkspaceTest.photoTrialPreservesOriginalAndRotatesPixels' --tests '*MovieTest.pressureRefusesExportThenRetrySucceeds' --tests '*MovieTest.cancelWhileEncoding' --tests '*MovieTest.cancelBatchedExport' --tests '*MovieTest.queueSerializesRetriesAndKeepsDistinctFiles'
```

* First run 7/8. Export cancellation, retry, queue, process exit, interrupted cleanup and primary-error preservation passed. The photo driver clicked Export before the studio had redrawn its enabled hit area following Save as.
* Rerun **8 tests, 8 passed, 0 skipped, 0 failed**. The driver now requests a fresh draw after an asynchronous operation before clicking. It used an isolated copy of `VClip-2026-12-29-10-32-01.png` from the game. The actual Studio controls rotated it clockwise, undid, redid, saved the named project and exported a lossless copy. The test compared every output pixel against the rotated input and the original file against its pre-edit bytes. This was the Java UI workspace, outside Minecraft. The packaged driver now shares those steps but the preceding game run failed before reaching them.
* `python src/bench/verify_outputs.py packaged5.log --capture-only --skip-photo` with explicit local binary paths verified all three MP4s. The first check, based on all stored samples, failed on the second file. Inspecting packet flags exposed the discard interval described above. The verifier checks both the container count and visible decoded count. The photo hash in the packaged check and the two-export mode still require a complete trial.

### Guarded rebuild after 8b2c003

An earlier Gradle daemon crashed in test compilation after a native allocation failed (`buildCleanup.log`). Windows also logged a separate Java game crash during that shortage. The build added memory pressure and may have contributed. A subsequent run (`finalRecheck.log`) ended after 52 passes with no Gradle verdict. Neither run counts as a successful build.

For Windows rechecks, `src/bench/windows_trial.py` at `f4ae877` runs the offline Gradle wrapper with one worker and a fresh JVM inside a Windows job. The local runner that produced `recheck8.log` predates this reusable version. The committed launcher also stops descendants if its own job handle closes. It refuses to start with under 6,000 MiB available commit, 1,500 MiB available physical RAM or 4 GiB disk. It samples twice per second and stops the test job at under 3,072 MiB commit or after 15 seconds under 160 MiB physical RAM. These are test precautions, not mod requirements. Do not run alongside another game. A forced stop invalidates that run and can leave benchmark files incomplete. Exit codes 0 and 3 propagated from child processes in local smoke checks. Simulated low commit stopped a sleeping child with runner status 98.

From the repository root, first set the JDK and fixture variables described in [Commands and test results](#commands-and-test-results). Use a fresh log name for each run. These offline tasks need a primed Gradle cache. The client uses the isolated benchmark world and needs an existing VClip replay of at least 29 seconds in `run/bench/clips`. To sample GPU and working set, run `src/bench/java/dev/vclip/gpu.ps1` in parallel, saving its lines as ASCII for `src/bench/report.py`. Use matching, trusted FFmpeg and FFprobe on PATH or specify both paths.

```powershell
python src/bench/windows_trial.py check
python src/bench/windows_trial.py build --log build-check.log
python src/bench/windows_trial.py full --log full-check.log
python src/bench/verify_outputs.py full-check.log
```

The remapped Minecraft 1.21.11 development JAR is `vclip-mc1.21.11-2.0.0-dev.1.jar` (1,799,056 bytes, SHA-256 `c7a55448c1ee8681b1d99922d923b6471c35ab90f46f2a9c723320729ad298a0`). All 175 entries passed ZIP integrity checks. The package includes the export writer teardown fix and excludes the test driver and EXEs. Metadata requires Java 21+, Fabric Loader 0.20.1+ and Fabric API 0.141.7+.

#### Build and media tests

`recheck8.log` finished with **BUILD SUCCESSFUL in 10m 1s**. The offline Windows wrapper command used `--no-daemon --console=plain --max-workers=1 -PpackagedTrial build mapTrialDriver` and the JVM options above. This was an incremental build with two tasks executed and twelve up to date. JUnit XML in `build/1.21.11/test-results/test` contained **101 tests, 100 passed, 0 failures, 0 errors and 1 skipped**. The only skip was `WindowCaptureTest.displayToReplay(Path)`. Whole-display recording was disabled. The isolated window test ran. The combined 100, 256, 500 and 1,000 edit test took 242.711 seconds with recovery, playback, cancellation, delivery and decode checks. The guard observed minima of 4,391 MiB available commit and 14 MiB physical memory. This was a pressure run and the elapsed time is not an unloaded benchmark.

### Guarded packaged client at f4ae877

`python src/bench/windows_trial.py full --log packaged7.log` ran Minecraft 1.21.11 with the packaged development mod, exited normally and finished in 7m 13s. The Windows guard observed minima of 4,611 MiB available commit and **37 MiB free physical RAM**. Median system CPU was already 99.6% during idle. These figures describe severe contention. They do not isolate the cost of Studio or establish a performance improvement.

| Scenario | Frames | Median FPS | 1% low | Frame ms p50 / p95 / p99 / max | Java CPU % | System CPU % | GPU engine % | Heap MiB median / peak | Working set MiB median / peak |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| idle | 863 | 98.52 | 3.80 | 10.15 / 43.15 / 100.62 / 597.82 | 46.8 | 99.6 | 32.0 | 408.0 / 471.0 | 890.0 / 891.0 |
| dashboard | 668 | 80.92 | 3.75 | 12.36 / 58.22 / 140.60 / 448.51 | 38.6 | 100.0 | 34.8 | 364.0 / 482.0 | 917.0 / 936.0 |
| paused | 1084 | 105.14 | 10.69 | 9.51 / 28.94 / 55.76 / 155.03 | 33.6 | 100.0 | 60.6 | 395.0 / 479.0 | 938.0 / 943.0 |
| preview | 598 | 87.21 | 2.16 | 11.47 / 71.62 / 165.14 / 694.57 | 25.9 | 100.0 | 45.0 | 407.5 / 492.0 | 961.0 / 965.0 |
| export | 3192 | 104.33 | 3.86 | 9.59 / 42.22 / 95.37 / 1082.10 | 28.0 | 100.0 | 36.9 | 405.5 / 514.0 | 970.0 / 975.0 |
| starting | 437 | 98.72 | 3.81 | 10.13 / 51.94 / 143.75 / 516.98 | 23.4 | 100.0 | 30.2 | 427.5 / 519.0 | 995.0 / 1001.0 |
| capture | 751 | 98.44 | 6.04 | 10.16 / 58.03 / 126.50 / 316.09 | 27.9 | 100.0 | 34.5 | 435.0 / 520.0 | 983.0 / 1001.0 |
| manual | 742 | 89.24 | 3.49 | 11.21 / 71.91 / 159.90 / 473.56 | 20.0 | 100.0 | 29.6 | 402.5 / 522.0 | 983.0 / 1002.0 |
| finalizing | 57 | 43.09 | 5.05 | 23.21 / 90.51 / 158.97 / 197.96 | 13.9 | 100.0 | 11.4 | 416.0 / 426.0 | 1002.0 / 1002.0 |
| live-dashboard | 124 | 32.55 | 2.64 | 30.73 / 134.03 / 336.97 / 386.28 | 15.6 | 100.0 | 15.2 | 473.0 / 499.0 | 1023.5 / 1024.0 |
| capture-preview | 456 | 52.90 | 3.66 | 18.91 / 83.86 / 192.11 / 296.80 | 21.8 | 100.0 | 32.0 | 449.0 / 550.0 | 1033.5 / 1042.0 |
| capture-export | 5298 | 101.67 | 7.60 | 9.84 / 38.43 / 80.95 / 275.76 | 28.1 | 100.0 | 42.0 | 465.0 / 562.0 | 888.0 / 966.0 |
| saving | 178 | 105.30 | 22.15 | 9.50 / 19.48 / 30.89 / 48.39 | 32.9 | 99.8 | 66.0 | 389.5 / 397.0 | 893.0 / 893.0 |

The first Home surface took 931 ms to become available asynchronously and 33 ms for the accompanying render-side work. In the measured dashboard interval the worst frame was 449 ms. Compared with a 598 ms idle maximum and earlier, less saturated runs, this is inconclusive about the remaining stutter. The recording target and frame-time requirements are still unmet.

Intel Quick Sync stalled after two frames and three held slots. At 17:00:59 the input watchdog reported a stall. At 17:01:00 replay restarted on libx264 at the requested 1280 × 720, 30 FPS, 5,000 kbps. The replacement encoder survived the manual take, Home, playback and simultaneous movie export. These are deltas between successive checkpoints, including time spent changing screens or finalizing files. The held column counts timeline slots with no new image. Queue depth is sampled. Latency includes waiting for assembly of a complete H.264 access unit.

| Phase | Output FPS | Held slots | Drops | Mean latency ms | Peak sampled queue |
|---|---:|---:|---:|---:|---:|
| Replay | 23.55 | 90 | 0 | 59.13 | 0 |
| Manual | 20.44 | 162 | 0 | 65.02 | 0 |
| Home including finalization | 14.11 | 152 | 0 | 87.07 | 0 |
| Playback | 20.21 | 138 | 0 | 66.01 | 0 |
| Concurrent export | 26.12 | 300 | 6 | 56.48 | 2 |

At the last export checkpoint the software session reported 3,152 frames submitted, 3,150 assembled, 842 held slots and 6 queue or timestamp drops. The two deliveries of the same real gameplay edit took approximately 45 seconds without replay and 77 seconds with replay, measured from log timestamps. Both succeeded after the previous run's failure. A single successful rerun does not establish long-session stability.

#### Media verification

`python src/bench/verify_outputs.py packaged7.log` with explicit FFmpeg and FFprobe paths checked H.264 stream metadata, visible packet counts and full decodes. All five 1280 × 720 files passed. Audio was off, so A/V error is unmeasured. The exports are constant-rate renders. Their frame counts do not imply 30 unique captured images every second.

| Local path under run/bench | Duration (s) | Visible / stored | Visible FPS |
|---|---:|---:|---:|
| clips/VClip-2026-12-29-17-01-34.mp4 | 16.766667 | 345 / 345 | 20.58 |
| clips/VClip-2026-12-29-17-03-14.mp4 | 30.000000 | 825 / 842 | 27.50 |
| clips/VClip-2026-12-29-17-03-26.mp4 (F8 after reset) | 12.633333 | 338 / 340 | 26.75 |
| vclip/exports/MatchedTrial (6).mp4 | 30.000000 | 900 / 900 | 30.00 |
| vclip/exports/MatchedTrial (7).mp4 | 30.000000 | 900 / 900 | 30.00 |

The packaged client invoked F9, F8 and F7 through Minecraft's key mappings. Home captures under `run/bench/screenshots` include 960×600 at scale 1, 1280×720 at 2, 1366×768 at 3, 1920×1080 at 2 and 2560×1440 at 4. In the inspected 960 and 1366 images the sidebar switches between icons and labels. At 960 the temporary save notification covers part of the lower media row. The 1280 editor capture showed a playhead consistent with 12.916 seconds. At 2560 the Photo studio displayed the 600×960 rotated image and the saved filename.

The trial exercised rotate, undo, redo, save as and export copy on the 960×600 F9 screenshot. Decoded RGB from `vclip/exports/VClip-2026-12-29-17-03-25-edit.png` matched a clockwise transform of `screenshots/vclip/VClip-2026-12-29-17-03-25.png` byte for byte (SHA-256 `1a7993e202e17b69d996af8fd77b03077788fd7e04a476269de41c0e749f619b`). Gameplay, screenshots and raw host logs remain local.

#### Delivered frame spacing in the two packaged trials

The trial verifier uses FFprobe packet presentation timestamps on the 30 FPS grid. It skips discarded pre-roll, sorts by display time and includes the last frame through the end of the video stream. A held slot is one 33.33 ms interval without a new presentation. A frame shown for 100 ms accounts for two held slots and one long presentation. This measures file timing. It cannot detect two distinct frames with identical pixels or establish whether the game, GPU, CPU, disk or encoder caused a hold. The verifier rejects malformed timing and gaps in a constant-rate trial export.

| Trial and local file suffix | Held slots | Presentations ≥100 ms | p99 (ms) | Maximum (ms) | First longest hold (s) |
|---|---:|---:|---:|---:|---:|
| 5 manual 10-31-26 | 9 | 1 | 33.33 | 233.33 | 8.333–8.567 |
| 5 replay 10-31-51 | 166 | 16 | 133.33 | 1766.67 | 5.333–7.100 |
| 5 F8 10-32-02 | 42 | 7 | 133.33 | 333.33 | 7.467–7.800 |
| 7 manual 17-01-34 | 158 | 28 | 266.67 | 466.67 | 12.333–12.800 |
| 7 replay 17-03-14 | 75 | 15 | 100.00 | 200.00 | 20.700–20.900 |
| 7 F8 17-03-26 | 41 | 7 | 166.67 | 300.00 | 6.100–6.400 |
| 7 MatchedTrial (6) | 0 | 0 | 33.33 | 33.33 | None |
| 7 MatchedTrial (7) | 0 | 0 | 33.33 | 33.33 | None |

These are different workloads. Trial 5's 30-second replay includes manual finalization, Home and editor playback. Counting back 30 seconds from the 10:31:48 save request places the worst hold around 10:31:23–25, inside the 10:31:22–26 manual finalization window. This estimate assumes negligible capture lag. The log does not prove causality. Trial 7's replay covers concurrent export. The next matched test should timestamp capture submission, encoder output and mux start/finish on the same clock, repeating the same scene with and without stopping a manual take. Recording smoothness remains a blocker.

Seven timing tests passed with `python -B -m unittest discover -s src/bench -p test_verify_outputs.py`. With the configured FFmpeg and FFprobe paths, `python src/bench/verify_outputs.py packaged5.log --capture-only --skip-photo` and `python src/bench/verify_outputs.py packaged7.log` decoded the eight files above and checked the trial 7 image. The first command intentionally excludes exports and photo verification for trial 5.
