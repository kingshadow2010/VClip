<img src="src/main/resources/assets/vclip/icon.png" width="88" alt="VClip">

# VClip Studio 2.0

**Development build 2.0.0-dev.1** · Reference profile Minecraft 1.21.11 · Fabric · Java 21 · Client only

Save the last stretch of gameplay with **F8**. Take a still with **F9**. Press **F7** to find them together, edit a copy, and save a project you can reopen later. Media processing stays on your computer.

This branch is for development and testing. For the published recorder see the [1.0.4 installation guide](docs/Stable-1.0.4.md) and [stable downloads](https://github.com/kingshadow2010/VClip/releases/tag/v1.0.4).

![VClip Home with captures from the Minecraft test world](docs/images/studio/home.png)

Home shows how much replay is ready to save. New profiles include Studio in replay. Disable **Record with Studio open** to exclude it. Check the health panel for the last measured frame rate, encoder, memory and audio inputs. The sliders on the banner change the layout, accent and widgets.

Hover over a clip for a silent preview, star it, or right-click to edit. The [media library](docs/images/studio/library.png) has quick filters for favorites and exports. Use the arrows to return to your previous collection. See the [dashboard guide](docs/Studio-guide.md#find-your-way-around-home) for shortcuts and capture settings.

## Capture the desktop on Windows

Under **Recording**, choose **Minecraft only → Desktop · primary monitor**. Read the privacy prompt, select **This session** and apply the change. Replay records the entire primary display while connected to a world, including apps and notifications when you switch away. Return to Minecraft to press your save key. Desktop video requires FFmpeg with Windows Graphics Capture. [See how to stop it and configure sound](docs/Studio-guide.md#capture-the-desktop).

## Make a cut

Open a clip's **…** menu in Media library and choose **Edit video**. Use the eight workspaces to prepare preview proxies, make frame-level edits, [reverse video and audio, freeze a frame, change speed](docs/Studio-guide.md#retime-a-clip), animate position, scale, rotation, opacity, masks, brightness, saturation and camera shake, grade footage and mix audio. [Composite layers](docs/Studio-guide.md#composite-two-layers) with a color key, blend modes, feathered shapes and reusable transitions. The [Color workspace](docs/Studio-guide.md#grade-a-video-layer) includes tint wheels, curves, RGB scopes, local 3D LUTs and a preview bypass. Export MP4 with H.264, HEVC or AV1 depending on your FFmpeg build. [Read the editor guide](docs/Studio-guide.md#cut-a-video) and [check performance and current limits](docs/Phase-2.md). Use a full installation of FFmpeg and ffprobe for video editing. The small capture-only distribution lacks required filters. Speed curves with audio require the Rubber Band filter.

![Rotation curve and masked gameplay layer in Minecraft](docs/media/studio-motion-1080.png)

## Prepare a still or title

Choose **Edit image** on a screenshot. Crop, tune color, draw, add type and export a new PNG or JPEG. Export only the graphics as a transparent PNG to reuse them over footage.

![Photo studio showing an F9 screenshot from the test world](docs/images/studio/photo.png)

Home, library, About and the photo editor were captured in Minecraft. The video editor screenshot shows playback in the Minecraft 1.21.11 development world.

## Install the development build

1. Use a separate Minecraft 1.21.11 instance with Java 21, Fabric Loader 0.20.1 or later and Fabric API 0.141.7 for 1.21.11. Close the game before changing JARs.
2. Build with the Gradle wrapper. On Windows run `gradlew.bat clean build` with JDK 25 for Loom and a Java 21 toolchain available. Copy only `build/1.21.11/libs/vclip-mc1.21.11-2.0.0-dev.1.jar` into that instance's `mods` directory. Disable other VClip and ClipX JARs in the test instance.
3. Put a trusted full FFmpeg and matching ffprobe in the instance's `vclip/bin` folder or select the absolute FFmpeg path under **F7 → Settings**. The development JAR contains no native executables.
4. Enter a world. Check the replay clock in Overview and save a short test clip. Open the [Studio guide](docs/Studio-guide.md) for settings, project recovery, audio privacy and troubleshooting.

## Development

The [current validation report](docs/Cloud-validation.md) covers the 16 packaged launch checks, Windows capture, recording benchmarks and open release blockers. See [earlier Studio trials](docs/Studio-validation.md) for previous performance traces. The [Studio guide](docs/Studio-guide.md) covers manual takes, compound editing, the mixer, voice-over, subtitles, motion and export jobs.

[Changelog](CHANGELOG.md) · [Architecture and roadmap](docs/Studio-roadmap.md) · [Test results and limits](docs/Studio-verification.md) · [Release checklist](docs/2.0-release.md)

See the [cloud benchmarks and artifacts](docs/Cloud-validation.md) and the [16 individual test targets and cloud results](docs/Production-audit.md). Pick a matching Minecraft, Java and Fabric API combination. A passing build alone does not establish recording performance. The [release checklist](docs/2.0-release.md) tracks what still needs to pass.

## Credits

Minecraft IGN: qEthernxlz  
Discord: king_shadow_20

Open the [ⓘ About](docs/images/studio/about.png) page in Studio to copy either name.
