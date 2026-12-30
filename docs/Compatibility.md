# Compatibility and native tools

For Studio 2.0 use the [candidate matrix and game trial](Production-audit.md). The following recorder tests and native package instructions apply to earlier builds. Studio requires full external media tools for editing.

## Studio capture troubleshooting

**Windows reports “D3D11 device unavailable”** — the Windows Graphics Capture process could not initialize Direct3D in this session. Check that the display is active, that Windows has a working graphics driver and that FFmpeg includes `gfxcapture`. Reconnect the display or retry from a hardware-backed session. VClip backs off after a device failure. Desktop capture always requires explicit opt-in. Never enable desktop recording to troubleshoot a missing game window.

**Studio is slower while exporting** — leave background work enabled on Windows or Linux. On Linux a lower priority is requested for an accessible absolute FFmpeg executable when `/usr/bin/nice` exists. This changes scheduling only. It cannot guarantee a frame rate or limit GPU load. Compare the actual recording rate, held slots and drops under **Recording health**. A 60 FPS target can still produce fewer distinct frames when rendering is slow.

## Verified on 21–22 December 2026

These results cover local singleplayer under the Fabric Loom development client, Windows x64, Java 21, Minecraft 1.21.11, Fabric Loader 0.19.3 and Fabric API 0.141.7+1.21.11. The production JAR was remapped and inspected separately. No user's existing launcher profile was used for the runs.

| Setup | Observed |
| --- | --- |
| Fabric API and VClip | Startup, world entry, key registration, 720p30 and 720p60 capture, F8 saves, dashboard, capture resumption and clean stop |
| Sodium 0.8.15, Iris 1.10.8, Lithium 0.21.4, ImmediatelyFast 1.14.4 loaded together | Same flow, Intel QSV. 900 frames at 30 FPS and 300 frames at 60 FPS. Both files fully decoded. No Iris shader pack enabled. |
| VulkanMod 0.6.8 | Windows Graphics Capture verified in-world after updating Intel UHD from 30.0.101.1340 (missing VK_KHR_dynamic_rendering) to 32.0.101.7095. F8 saved H.264 gameplay at 720p60 and 480p120. Quick Sync stalled and recovery shortened one clip. High repeat rates at 120 FPS. See [measurements](../benchmarks/REPORT.md). Other operating systems disable this backend. |

The four additional OpenGL mods were tested as a group. Different mod builds, shader packs, full modpacks, multiplayer, macOS, Linux, display transitions and extended recording sessions remain unverified. Tested hardware encoding was Intel Quick Sync. NVIDIA NVENC and AMD AMF have runtime probes but no successful device test here. Software libx264 was exercised independently. The 120 FPS option sets the output cadence. Capturing 120 distinct frames per second requires sufficient game, capture and encoder throughput. No operating-system process priority override is applied.

See [the benchmark report](../benchmarks/REPORT.md) for timings and test methods. See [the architecture notes](Architecture.md) for the single mixin and audio limitations.

## Native tools

The Windows x64 JAR includes two separate command-line programs, FFmpeg and ffprobe. VClip uses local pipes and files. It does not load FFmpeg as a Java or native library. See [the exact build recipe](../native/build.sh), [toolchain setup](../.github/workflows/media.yml) and [release downloads](https://github.com/kingshadow2010/VClip/releases/tag/v1.0.2). The media-source archive contains the pinned source inputs, dependency notices and build scripts. The tools are built with GPL version 3 enabled. Keep the notices, license and corresponding source available if redistributing. See [FFmpeg licensing](https://ffmpeg.org/legal.html).

On first use VClip checks the included executables and notices against [SHA-256 hashes](../native/checksums.sha256) and extracts them under the current user's .vclip/runtime directory. Missing or corrupt files are restored on the next launch. The cache is shared between instances. No network installation is performed. To use a different pair, configure the full FFmpeg executable path under Settings. The standard JAR uses external tools exclusively.

### Reproduce the package

1. Extract the four files ffmpeg.exe, ffprobe.exe, NOTICE.txt and COPYING.GPLv3 from dev/vclip/native/win64 inside the released Windows JAR into dist/windows-media.
2. Run `gradlew.bat clean build windowsJar` on Java 21. The ordinary JAR goes to build/libs and the bundled JAR goes to dist. The packaging task rejects files that differ from the saved checksums.
3. For an independent native rebuild use the MSYS2 UCRT64 environment in the workflow and run `bash native/build.sh` in a clean checkout. To reuse the release inputs, extract media-source.tar outside the checkout and set VCLIP_SOURCES to the absolute path of the extracted sources directory before running the script. Native output can differ across toolchains. Verify your build, preserve the notices, and regenerate native/checksums.sha256 for your own artifacts before packaging.
4. On Windows, run `./native/verify.ps1` in PowerShell from the project root to check clean extraction, H.264 output, decoding, PNG generation and repair in a temporary home under build/.
