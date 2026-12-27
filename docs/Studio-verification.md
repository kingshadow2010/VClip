# Studio verification · 2.0.0-dev.1

## Dashboard and capture pass · Minecraft 1.21.11

The clean offline build passed 78 tests with zero failures or errors. One full-monitor capture test was intentionally left off. The enabled Windows test captured its own animated window and verified saved frame counts. The replay pipeline tests exercised 720p30, 720p60 and 720p120 settings. The UI tests included back and forward navigation, staged audio, a storyboard from a local video, favorites, batch selection, sidebar resizing and customization persistence. The remapped development JAR passed its ZIP integrity check and declares Minecraft 1.21.11, Java 21+, Fabric Loader 0.20.1+ and Fabric API 0.141.7+. Supply FFmpeg and ffprobe separately.

This pass used the isolated Windows Fabric test world, the standard OpenGL renderer, real F8 replays and F9 screenshots. The game ran twice. I reviewed the captured pages at 1280×720, including Home, the grid, search bar and type controls, the list, Screenshots, the file menu, Photo studio, Recording, Audio, Performance, Storage, Settings and About. The second pass switched to compact mode and restored the original layout. I also checked the lettering, icons and thumbnail details at native size. The final Audio change suppresses a redundant hover hint when its text already fits. It was made after the game screenshots.

| In-game Home | GUI scale | Layout |
| --- | --- | --- |
| [1280×720](images/studio/home-720.png) | Auto, then 1 | Icon rail and [compact option](images/studio/home-compact.png) |
| [1366×768](images/studio/home-768.png) | 1 | Expanded sidebar |
| [1920×1080](images/studio/home-1080.png) | 2 | Icon rail |
| [2560×1440](images/studio/home.png) | 3 | Expanded sidebar |

The dashboard now compensates for rounding between Minecraft's logical screen and its physical projection. Text baselines and divider coordinates use device pixels. The landscape is generated locally and cached. A per-screen, access-ordered cache retains at most 12 resized previews with a combined limit of 3,145,728 pixels, roughly 12 MiB of pixel data. The library requests one silent video storyboard at a time. These limits exclude the dashboard texture, source images and the replay buffer.

Both saves used 1280×720 H.264 at a 30 FPS target with audio off. FFprobe counted the video samples below. Both files decoded through FFmpeg with `-xerror` and exit status 0.

| Encoder | Duration | Samples | Mean video FPS | Save time | Game FPS during save |
| --- | ---: | ---: | ---: | ---: | ---: |
| Intel QSV | 11.967 s | 228 | 19.05 | 1.314 s | 43.3 |
| libx264 after QSV stalled | 4.233 s | 91 | 21.50 | 1.051 s | 37.8 |

These are short startup samples. The game was loading chunks and the second session restarted the buffer after a hardware encoder stall. It kept recording on software and resumed after Studio closed. The shorter file contains only the new session. Held time slots extend playback without adding distinct samples. The dashboard reports recent encoded FPS separately from the target. Neither run sustained the target over the saved interval. The two runs do not isolate UI overhead or establish steady-state performance.

The checks cover specific paths through the UI. No new validation of every control at every size, physical high-DPI monitors, audio devices, VulkanMod or shader packs is implied. About uses a Modrinth search because the canonical project address is unconfirmed. Only the development branch is updated.

## Editor trial on studio/2.0

Run `gradlew.bat runClient -Pbench -PeditorBench` with the full FFmpeg pair and a previously captured VClip MP4 of at least 15 seconds in the isolated library. This run used Minecraft 1.21.11 at 1280 × 720 in singleplayer, replay disabled. The driver opened one gameplay clip, waited for a decoded frame, played it, captured the monitor, exported the timeline and returned to gameplay. The resulting EditorTrial.mp4 passed a full FFmpeg decode with `-v error -xerror`.

| Phase | Samples | Median game FPS | Java CPU % | Used heap MiB | Java GPU 3D % |
|---|---:|---:|---:|---:|---:|
| Gameplay after warmup | 8 | 105.5 | 34.96 | 436.5 | 32.4 |
| Paused editor | 7 | 70 | 33.95 | 461 | 48.35 |
| Preview | 7 | 75 | 35.10 | 441 | 42.95 |
| Export | 9 | 49 | 27.68 | 545 | 30.8 |
| Gameplay after close | 10 | 105 | 26.09 | 483.5 | 38.15 |

A second run after fixing the visibility of the Tracks button produced median FPS of 111, 106, 86.5, 50 and 92.5 respectively. The second export also passed a full decode. The variation between runs calls for longer measurements before drawing conclusions about idle performance.

Medians from short consecutive phases, approximately one sample per second. The GPU column uses the Windows 3D engine for the game PID matched by wall clock (7, 6, 6, 7 and 8 samples). Java CPU and heap exclude FFmpeg. These are game frame rates, independent of video cadence. Export visibly reduced throughput. This trial cannot establish overhead relative to a mod-free launch or predict concurrent recording performance.

A separate single-thread decode and scale to 640 × 360 over 30 seconds of 720p gameplay (480 video samples) took a median 0.828 CPU seconds from the source and 0.562 from the proxy across three runs. Median elapsed times were 0.559 and 0.553 seconds. Median FFmpeg peak RSS was 23,964 and 20,456 KiB. Proxy preparation itself took 2.373 seconds and 4,638,000 bytes. Repeated decoding may save CPU, but this test shows little wall-clock benefit. Leave proxies off for short edits.

The clean build ran 48 tests with 46 passing and two opt-in Windows capture checks skipped. A subsequent CutTest run passed all five cases, including a new one-hour model round trip with 32 lanes, 24 segments, 128 markers and a 120 FPS grid. This checks project limits without rendering an hour of media. The production JAR excludes the benchmark driver.

### Remaining validation and engineering

* Repeat with F8 replay active, desktop capture, live audio, different GPU backends and packaged builds. Stress long 4K exports, dense layers, memory pressure and repeated open/close cycles.
* Keep the 24-segment limit while FFmpeg opens an input per segment. For longer projects, schedule bounded ranges with transition overlap and a shared audio clock before lifting the limit.
* Additional work includes group and nested edits, ramps and reverse, masks and chroma key, tracked titles, scopes and LUTs, transition presets, standalone sound imports, waveforms, metering and voice-over. Adaptive preview budgets, configurable cache and worker limits, shortcut customization and queued delivery also remain open.

## Earlier dashboard refresh on studio/2.0

The clean offline build for 1.21.11 passed 41 tests with zero failures. Two opt-in Windows capture tests were skipped. The dashboard test used local recordings and screenshots to check favorites, customization, scrolling and opening filtered images.

The Windows Minecraft 1.21.11 development client ran in the isolated bench instance. The UI run visited Home, library, recording, audio, performance, storage, settings, About, screenshots and photo editing at 1280×720. Home was also captured at 1366×768, 1920×1080 and 2560×1440 with GUI scales 1, 2 and 3 respectively. The test used the benchmark world and local sample media. The [1440p dashboard](images/studio/home.png) and [replay health panel](images/studio/replay-health.png) are game screenshots.

A second run used F9 and F8 with software H.264 at 1280×720 and audio off. Both clips decoded through FFmpeg with `-xerror`. FFprobe reported the following results.

| Target | Duration | Video samples | Mean samples/s | Save time |
| --- | ---: | ---: | ---: | ---: |
| 30 FPS | 30.00 s | 480 | 16.0 | 2.244 s |
| 60 FPS | 4.95 s | 226 | 45.7 | 1.264 s |

The encoder held frames when the game could not supply a new one. The target rate and timeline ticks in the save log overstate the number of encoded samples in this run. These measurements include other workloads and cannot isolate recording overhead. The dashboard run did not cover VulkanMod, microphone capture, desktop capture or a long session.

## Earlier Home, desktop video and About

A clean offline 1.21.11 build on Windows completed in 1 minute 32 seconds. **41 tests passed, zero failed, zero skipped**. Both Windows capture tests and the workspace tests were enabled. The run used matching full FFmpeg and ffprobe executables. The earlier recording-tool path in OneClient returned access denied for ffprobe, so these results do not verify that installation.

* The display test acquired the primary monitor with Windows Graphics Capture and fed at least 30 frames through libx264 into the rolling buffer. It checked an in-memory snapshot without saving the desktop. The separate animated-window test finalized an MP4 and checked its decoded frame count.
* Home tests exercised recent media, filtered navigation, scrolling, history and the quick settings menus. Studio tests checked the desktop confirmation, source switch, reset on config reload, About and compact navigation. The editor test decoded a thumbnail from the exported movie before reopening the project.
* In an earlier run, a display stopped delivering updates for five seconds. Desktop mode now reports **No updates** and allows a minute before reopening a quiet source. The test uses a moving target. Extended monitor sleep and wake remain unverified.
* Minecraft 1.21.11 launched twice in the isolated Fabric singleplayer world. The updated UI run captured 19 screens, including Home with loaded thumbnails, About with both handles, the Recording source selector and the video preview. The new Home, library and About documentation images come from these runs. Replay was disabled for UI testing. The live monitor test ran separately, so switching sources and saving desktop clips with F8 during play still need a manual check.
* The remapped development JAR identifies Minecraft 1.21.11 and VClip 2.0.0-dev.1. It contains the Home and About screens and excludes the benchmark entrypoint.

## Earlier baseline

Windows · Core i3-1115G4 · Intel UHD Graphics · Java 21 game · Minecraft 1.21.11 · Fabric Loader 0.20.1 · Fabric API 0.141.7. Gradle ran under JDK 25 with Loom 1.19.7. The 1.21.11 build retains the existing dependency pins.

A clean offline build completed in 1 minute 48 seconds with the optional Windows test enabled. **37 tests passed, zero failed, zero skipped** in the JUnit reports. Earlier runs without the explicit window opt-in skipped that test. The build reports Gradle deprecations.

| Test suite | Passed | Coverage |
| --- | ---: | --- |
| ReliabilityTest, ReplayTest, WriteWatchdogTest | 17 | Settings and migration, frame timing, ring and save behavior, recovery, audio mixing, retention and real muxing |
| StudioTest, WorkspaceTest | 5 | Dashboard actions, compact size, editing real samples, undo and redo, saving and reopening projects, export |
| PicturesTest, PhotoTest | 7 | Image size, pixels, malformed media, annotations, transparent layers, project references and files |
| CutTest, MovieTest | 7 | Timeline arithmetic and track rules, seek, playback, mute, rendered graphics, A/V output and cancellation |
| WindowCaptureTest | 1 | Windows Graphics Capture of the test's own animated window and decoded frame count |

The optional capture path test uses a native window handle. It does not establish VulkanMod compatibility. The movie tests use a locally generated test signal and full FFmpeg. The tests measured PCM length and signal, muted the track, decoded a composited H.264/AAC export and checked a timed overlay in the output. They did not test physical microphone, speaker or desktop loopback devices.

## Live Minecraft checks

The development runner created a dedicated creative singleplayer world under `run/bench`. It checked single key registration, binding conflicts and F8 saves, opened the dashboard and exercised navigation. A real default binding collision with F6 was found and fixed by choosing F9. Follow-up runs saved a 1280 × 720 PNG with replay disabled and opened the actual photo and video workspaces using library actions. The singleplayer server shut down cleanly. The full edit, export and project round trips used the automated dashboard renderer with copies of the game captures. A separate packaged-mod launcher test is still due.

### Recording sample

One early Studio run used a 1280 × 720 development client, VSync off, a 120 FPS game cap, view distance 4, simulation distance 5, software H.264 and audio off. The stationary interval came first, followed by a rotating camera. Sampling occurred approximately once per second. Values are arithmetic means. The time windows are seconds from the end of the 15 second warm-up, excluding the upper bound.

| Activity | Window | Samples | Game FPS | JVM CPU | Used Java heap |
| --- | ---: | ---: | ---: | ---: | ---: |
| Idle, replay off | 0–12 | 10 | 46.6 | 59.2% | 446 MiB |
| Turning, replay off | 12–19 | 7 | 50.6 | 35.3% | 520 MiB |
| Turning, 720p30 target | 23–56 | 31 | 81.5 | 36.5% | 512 MiB |
| Turning, 720p60 target | 66–79 | 13 | 77.8 | 41.2% | 556 MiB |

The runs share a warming world. The baseline includes world loading. CPU is the JVM's process load. Heap excludes FFmpeg, native buffers, GPU memory and driver allocations. GPU utilization and whole-system RAM were not measured. These samples cannot establish an FPS cost or speedup.

| Save target | MP4 duration | File bytes | Finalization | Game FPS during save | Decoded frames | Largest frame interval |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| 720p30 | 30 s | 16,864,559 | 834 ms | 93.6 | 770 | 1.100 s |
| 720p60 | 5 s | 4,853,416 | 1,432 ms | 36.9 | 258 | 0.083 s |

Both gameplay MP4s decoded fully with FFmpeg `-v error -xerror -f null` and exit code 0. The frame counts use ffprobe's decoded presentation timestamps after the MP4 edit list. Dividing by playable duration yields **25.7 and 51.6 frames per second**. Stream metadata can include preroll and is insufficient to infer motion cadence. Held frames and a long gap remain a release concern. The early gameplay sample predates the final editor integration. Repeat under matched workload before making performance claims.

The final automated encoder tests also exercised libx264 at 720p30 and Intel Quick Sync at 720p60 and 720p120. Their mux and verify times were 307, 357 and 384 ms. Synthetic input throughput does not establish real-time gameplay performance.

## Repeating the checks

Use a clean checkout and test-only instance. The benchmark modifies settings and creates a world only in its run directory. Use a trusted recording pair with gfxcapture and a full editing pair. Run the benchmark first if you need to generate private test fixtures. Keep those files out of version control.

1. Set `VCLIP_TEST_FFMPEG` to the recording executable and run `gradlew.bat runClient -Pbench -PsoftwareBench`. The runner saves two gameplay MP4s and a PNG. The optional `-PuiBench` mode uses existing MP4s and a full FFmpeg installation to exercise the editors.
2. Set `VCLIP_EDIT_FFMPEG` to the full FFmpeg executable, `VCLIP_STUDIO_SAMPLES` to the absolute `run/bench` path and `VCLIP_TEST_WINDOW=1` only in an interactive Windows session. Each executable needs a sibling ffprobe. The additional `VCLIP_TEST_DISPLAY=1` check captures the entire primary monitor in memory while a small test window animates. Close sensitive apps first. It does not save any desktop frames or clips.
3. Run `gradlew.bat clean build` without benchmark properties. Check `build/1.21.11/reports/tests/test/index.html`, the JUnit XML and the JAR's fabric.mod.json. An ordinary build without integration fixtures can skip tests.
4. Review the images in `build/review`, examine captured frame timestamps and decode each MP4 from start to end. Test real playback and device sync separately.

See the [release checklist](2.0-release.md) for remaining coverage. No compatibility claims for other renderers, launchers or game versions follow from this run.
