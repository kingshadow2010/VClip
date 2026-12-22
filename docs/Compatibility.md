# Compatibility and native tools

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

The personal Windows x64 build packages the two executables and vendor notices inside the mod. Run `gradlew.bat windowsJar` with the exact files below in `dist/install/vclip/bin` to reproduce it. The first lookup each session verifies cached binaries against pinned SHA-256 hashes and replaces missing or damaged files. The cache is shared across instances. Keep this package for personal use. The ordinary Gradle build still uses external tools.

VClip uses an external executable pair. The local installation folder for this PC has separate ffmpeg.exe and ffprobe.exe files with the vendor's LICENSE and README.txt, outside the JAR. These are Windows x64 static executables. Download builds for other platforms from the [FFmpeg download page](https://ffmpeg.org/download.html). VClip uses no JavaCV or JNI encoder bindings.

The [Gyan release essentials archive](https://www.gyan.dev/ffmpeg/builds/) used here reported version 9.1. Its README identifies GPL v3 and [FFmpeg revision 74e4393595](https://github.com/FFmpeg/FFmpeg/commit/74e4393595). The downloaded ZIP matched the published SHA-256 value `b9bbbb3acece000cbeec994f856649354e52c773807841e78908374b24d658fd`. The rolling release URL may later deliver a different build.

Keep the local install copy for personal use. For distribution, supply the mod separately and point users to a trusted FFmpeg download. If redistributing native executables, check the precise build's license, notices, corresponding source and build script requirements for FFmpeg and its linked components. A link to one upstream revision alone does not supply that material. Review [FFmpeg's licensing and patent guidance](https://ffmpeg.org/legal.html) and applicable codec licensing before distribution. This checkout contains no Minecraft assets, third-party performance mod binaries or native codecs in the source archive. Screenshots show the test world and VClip interface.
