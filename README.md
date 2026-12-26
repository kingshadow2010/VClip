<img src="src/main/resources/assets/vclip/icon.png" width="88" alt="VClip">

# VClip Studio 2.0

**Development build 2.0.0-dev.1** · Minecraft 1.21.11 · Fabric · Java 21 · Client only

Save the last stretch of gameplay with **F8**. Take a still with **F9**. Press **F7** to find them together, edit a copy, and save a project you can reopen later. Media processing stays on your computer.

This branch is for development and testing. For the published recorder see the [1.0.4 installation guide](docs/Stable-1.0.4.md) and [stable downloads](https://github.com/kingshadow2010/VClip/releases/tag/v1.0.4).

![Media library in the development Minecraft world](docs/images/studio/library.png)

## Make a cut

Open a clip's **…** menu in Media library and choose **Edit video**. Split a moment onto a second video track, layer a title, adjust the mix and export an H.264 MP4. Use a full installation of FFmpeg and ffprobe for video editing. The small capture-only distribution lacks required filters.

![Video studio showing two parts of a gameplay clip on the timeline](docs/images/studio/video.png)

## Prepare a still or title

Choose **Edit image** on a screenshot. Crop, tune color, draw, add type and export a new PNG or JPEG. Export only the graphics as a transparent PNG to reuse them over footage.

![Photo studio showing an F9 screenshot from the test world](docs/images/studio/photo.png)

The library and photo screenshots come from the live game. The timeline view comes from the dashboard test renderer using real footage from the same development environment.

## Install the development build

1. Use a separate Minecraft 1.21.11 instance with Java 21, Fabric Loader 0.20.1 or later and Fabric API 0.141.7 for 1.21.11. Close the game before changing JARs.
2. Build with the Gradle wrapper. On Windows run `gradlew.bat clean build` with JDK 25 for Loom and a Java 21 toolchain available. Copy only `build/1.21.11/libs/vclip-mc1.21.11-2.0.0-dev.1.jar` into that instance's `mods` directory. Disable other VClip and ClipX JARs in the test instance.
3. Put a trusted full FFmpeg and matching ffprobe in the instance's `vclip/bin` folder or select the absolute FFmpeg path under **F7 → Settings**. The development JAR contains no native executables.
4. Enter a world. Check the replay clock in Overview and save a short test clip. Open the [Studio guide](docs/Studio-guide.md) for settings, project recovery, audio privacy and troubleshooting.

## Development

[Changelog](CHANGELOG.md) · [Architecture and roadmap](docs/Studio-roadmap.md) · [Test results and limits](docs/Studio-verification.md) · [Release checklist](docs/2.0-release.md)

The 1.21.11 target keeps the existing dependency pins. Earlier game ports, alternate renderers and extended recording sessions still need separate validation for Studio.
