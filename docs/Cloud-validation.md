# Cloud validation for VClip Studio 2.0

## Recording, replay saves and editor seeks

### Local checks on the development branch

The Windows trial used Java 25 to run Gradle with strict dependency verification, Minecraft 1.21.11 and an isolated game directory. The packaged smoke driver opened Studio, saved a fresh 1280×720 PNG and decoded it (`VCLIP_PNG_OK`, `VCLIP_STARTUP_OK`). This was a direct screenshot call before the toolbar label fix. It does not confirm gameplay hotkeys or the other 15 targets.

`node --test "ci/*.test.mjs"` passed 16 tests. `python -B -m unittest discover -s src/bench -p test_verify_outputs.py` passed seven. The replay integration test finalized and decoded five-second 720p clips at 30 (libx264), 60 and 120 FPS (Intel QSV). These are generated input frames. They establish file integrity, not in-game capture speed.

For editor tests use a full FFmpeg build via `VCLIP_EDIT_FFMPEG`. The capture-only Windows tools lacked filters required by 38 tests. The full Windows 9.1 build used here matched the [WinGet archive digest](https://github.com/microsoft/winget-pkgs/blob/master/manifests/g/Gyan/FFmpeg/9.1/Gyan.FFmpeg.installer.yaml). It is outside the mod and game installation. A subsequent recording test timed out when Windows refused to start the capture executable (CreateProcess error 5). Record rerun results separately.

### Cross-platform checks

The previous runs below predate these changes. Do not use those results to qualify this revision.

* Windows pipe input waits for new data before reclaiming the oldest queued frame. Test both window and primary display on a Windows graphics session, including a stationary desktop, slow encoder, resize, device removal and restart. Verify that queue drops are counted, encoder-owned buffers stay intact and capture never changes source automatically. The diagnostic tests alone cannot qualify a device.
* Paused video seeks check only the visible layers at the cursor. Playback and export still validate the whole project. Test missing files in gaps, boundaries, hidden tracks, cancellation and still images. Compare seek latency on the same 100, 256, 500 and 1,000-edit projects.
* Each packaged startup must emit `VCLIP_PNG_OK` for a newly written, decoded dashboard image at the framebuffer dimensions and `VCLIP_STARTUP_OK`. This verifies registration and a direct screenshot path. Exercise F7, F8 and F9 separately in a world.
* Compare replay save time, allocation and writer stalls at 30 and 60 FPS, including repeated saves inside one keyframe interval, sparse capture, eviction and saving a full buffer. Run `ReplaySnapshotTest` against the packaged code's replay implementation and decode saved files. Check duration and audio start time.
* The 1.21.11 matched trial must emit `VCLIP_READBACK_OK <fps> 8` for each target before sampling. This uses a test framebuffer and a forced finish outside the measured window. Check channel order, orientation, timestamps and state restoration on the real default framebuffer as well. A software renderer cannot validate a GPU driver.
* Run `TakeRunTest` and a manual recording spanning at least two keyframe-aligned runs. Compare file-open counts, queue pressure and encoded throughput at the same settings. Interrupt a take during each run and during remux, then check temporary files and existing recordings.
* The matched trial must preserve both original clips, save a new manual recording and two distinct replays, and finish two exports. Inspect `media.md` for decoded frame counts, presentation gaps and stream offsets. Frame rate here includes held pictures. Audio offsets measure stream timing only. Verify actual synchronization with a recorded visual and audio cue before qualifying audio.
* Run `node --test ci/trial*.test.mjs` and both candidate and packaged client workflows on the same revision. Run both 1280×720 profiles at 30 and 60 FPS with a 30-second buffer. A changed target must fail the trial. Keep strict dependency verification enabled. Review each target's test XML for skips. The packaged client report in `trial.md` separates render speed from encoding speed and includes frame-time tails, queue drops and held frames. Re-run the same measurement code on the baseline before drawing performance conclusions.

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
