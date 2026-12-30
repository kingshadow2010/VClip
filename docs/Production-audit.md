# Studio 2.0.0 release review

See the [latest cloud validation](Cloud-validation.md) for the new results. The measurements below describe earlier revisions.

Development builds use **2.0.0-dev.1**. There is no wildcard 1.21.x JAR. A target in the build matrix means we test that combination. Release support requires a passing packaged game, capture, editing and export on the same revision.

## Target inventory

Use Fabric Loader 0.20.1 and the Fabric API build for the exact game. CI runs Loom on JDK 25 and supplies a Java 21 toolchain for 1.21 builds. The game runtime is listed separately.

| Minecraft | Java | Fabric API pin |
| --- | ---: | --- |
| 1.21 | 21 | 0.102.0+1.21 |
| 1.21.1 | 21 | 0.116.0+1.21.1 |
| 1.21.2 | 21 | 0.106.1+1.21.2 |
| 1.21.3 | 21 | 0.114.1+1.21.3 |
| 1.21.4 | 21 | 0.116.0+1.21.4 |
| 1.21.5 | 21 | 0.128.2+1.21.5 |
| 1.21.6 | 21 | 0.128.2+1.21.6 |
| 1.21.7 | 21 | 0.129.0+1.21.7 |
| 1.21.8 | 21 | 0.136.1+1.21.8 |
| 1.21.9 | 21 | 0.134.1+1.21.9 |
| 1.21.10 | 21 | 0.138.3+1.21.10 |
| 1.21.11 | 21 | 0.141.7+1.21.11 |
| 26.1 | 25 | 0.145.1+26.1 |
| 26.2 | 25 | 0.161.2+26.2 |
| 26.3 | 25 | 0.170.0+26.3 |
| 26.4 | 25 | 0.169.4+26.4 |

Check the [Fabric game index](https://meta.fabricmc.net/v2/versions/game) and [API repository](https://maven.fabricmc.net/net/fabricmc/fabric-api/fabric-api/) when updating pins. The port task shares the recording engine and editor. It generates target-specific client sources, including a legacy texture adapter and a separate 26.4 adapter. PresentMixin is required. A missed hook must fail startup.

## Evidence by revision

* [0ee5ae3 build matrix](https://github.com/kingshadow2010/VClip/actions/runs/52527926908) passed on 15 targets. 1.21.9 hit dependency rate limiting and the retry was cancelled. Each green target ran seven Python tests and reported 101 Java cases, 96 passed and five skipped. Three need real footage and two need Windows. The matrix checked client metadata, mixin, entry point, class version, dependencies, exclusion of test drivers and native binaries, and the SHA-256 sidecar.
* [0ee5ae3 packaged game](https://github.com/kingshadow2010/VClip/actions/runs/52527927031) used a fresh singleplayer world in Minecraft 1.21.11 on Linux with Xvfb and Mesa llvmpipe. The isolated test driver exercised the F9, F8 and F7 paths. F8 reported no conflict. Three additional workspace cases passed with the captured media, covering editing, Home collections and non-destructive photo rotation. The run collected dashboard images. Image collection alone does not establish visual quality.
* The later [startup matrix](https://github.com/kingshadow2010/VClip/actions/runs/52737488092) adds a separate Fabric driver to launch the packaged mod, check key registration, open Studio from the title screen, wait for readiness and close. This does not load a world or exercise recording.

### Software-rendered game trial

Median of approximately one-second samples from VCLIP_SAMPLE by benchmark stage. CPU is the Java process load reported by the JVM. Heap is used Java heap, excluding native allocations and FFmpeg. These stages differ in length and workload. They cannot measure isolated GPU cost or establish a hardware FPS regression.

| Stage | Samples | Median game FPS | Median process CPU | Peak sampled heap (MiB) |
| --- | ---: | ---: | ---: | ---: |
| Replay disabled | 6 | 17 | 71.28% | 407 |
| Replay target 30 | 37 | 15 | 68.33% | 536 |
| Replay target 60 | 17 | 17 | 67.99% | 560 |
| Studio open with replay | 13 | 8 | 82.30% | 556 |

FFprobe reported 1280×720 H.264 for both captures. The 30-second clip averaged 3615/227 fps (15.93). The 4.983-second clip averaged 351/20 fps (17.55). Both decoded through FFmpeg with error termination enabled. The game advanced five frames during the first save (410 ms) and four during the second (335 ms). Sampled frame queue drops were zero. The render loop supplied fewer frames than requested and the held count increased. Zero queue drops does not imply smooth output.

No trustworthy 1% low can be calculated from one-second FPS samples. A matched vanilla baseline, per-frame timings, GPU utilization, encoder latency, audio drift, extended sessions and hardware fallback still need measurement. The Studio stage ran slowly. Retain this result when comparing future builds.

## Feature coverage and gaps

| Area | Evidence and remaining checks |
| --- | --- |
| Replay and screenshots | Real output on 1.21.11 above. Repeat at gameplay speed, through world changes and during resource reload. |
| Manual takes, microphone, loopback, desktop | Implemented paths. Verify consent, source changes, device loss, A/V sync and stop during export on Windows. Desktop must stay opt-in. |
| Dashboard, media and photo | Home and photo tests ran. Inspect actual layouts, focus, scale, keyboard navigation and library file operations on each client family. |
| Timeline, compounds, projects | Recheck large projects, undo, recovery, missing sources, proxy invalidation and cancellation using real recordings. |
| Retime, grade, masks, compositing, titles, captions | Compare decoded frames against preview across ports. Motion compensation requires minterpolate. Tracking follows position only. |
| Mixer and voice-over | Automated signal tests do not validate a microphone or speakers. Check gain, mute, peaks and device failure with explicit consent. |
| Export queue and codecs | Queue is session-only. Verify HEVC, AV1, H.264, hardware probe and software fallback per environment. |
| Compatibility | Test Windows, hardware encoders, alternate renderers and other mods separately. Earlier [integration traces](Studio-validation.md) concern earlier binaries. |
| Distribution | Review dependency verification metadata, licensing, exact release identity, destinations and checksums before tagging. No automatic promotion from a branch build. |

## Reproduction

Run `python3 -B -m unittest discover -s src/bench -p test_verify_outputs.py`. Set VCLIP_TEST_FFMPEG and VCLIP_EDIT_FFMPEG to a trusted full FFmpeg executable with matching ffprobe. Use `bash gradlew --no-daemon -Pmc=1.21.11 clean build`, then `bash gradlew --no-daemon -Pmc=1.21.11 -PsmokeTrial verifyPackagedClient` in an isolated graphical environment. The [client workflow](../.github/workflows/client.yml) runs the separate, longer packaged game trial. Only use fresh disposable instances for these drivers.
