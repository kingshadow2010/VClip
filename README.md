<img src="src/main/resources/assets/vclip/icon.png" width="120" alt="VClip icon">

# VClip 1.0.4

VClip keeps a rolling video of recent gameplay in memory. Press **F8** to save the preceding seconds as an H.264 MP4. Play can continue during the save. **F7** opens the dashboard.

![VClip running in Minecraft at 1280 × 720](docs/images/overview.png)

[My Clips](docs/images/clips.png) · [Recording](docs/images/recording.png) · [Compatibility](docs/Compatibility.md) · [Engineering notes and audit](docs/Architecture.md)

## Installation

Choose the file for your exact Minecraft release. All files use mod version **1.0.4**. The five new ports are client builds with external media tools. They have not been playtested in Minecraft.

| Minecraft | Java | Fabric API for that game version | File |
| --- | --- | --- | --- |
| 1.21 | 21 | 0.102.0 | vclip-mc1.21-1.0.4.jar |
| 1.21.11 | 21 | 0.141.7 | vclip-1.0.4.jar or vclip-1.0.4-windows-x64.jar |
| 26.1 | 25 | 0.145.1 | vclip-mc26.1-1.0.4.jar |
| 26.2 | 25 | 0.161.2 | vclip-mc26.2-1.0.4.jar |
| 26.3 | 25 | 0.170.0 | vclip-mc26.3-1.0.4.jar |
| 26.4 | 25 | 0.169.4 | vclip-mc26.4-1.0.4.jar |

1. Download from the [1.0.4 release](https://github.com/kingshadow2010/VClip/releases/tag/v1.0.4). Install Fabric Loader 0.20.1 or later and the matching Fabric API. The original 1.21.11 release also supports Loader 0.19.3. Keep the mod off dedicated servers. Disable the previous ClipX JAR in this instance to avoid two recorders competing for keys and graphics resources. Keep its settings and videos.
2. Close Minecraft. Open the instance's game folder, the one containing `mods` and `options.txt`. For a standard launcher this is usually `.minecraft`. For a launcher with profiles, use the selected profile's folder.
3. Choose **one** JAR and put it in the instance's **mods** folder. Disable previous VClip and ClipX JARs. Keep your settings and clips.

   * **1.21.11 only** [Windows x64 with FFmpeg included](https://github.com/kingshadow2010/VClip/releases/download/v1.0.4/vclip-1.0.4-windows-x64.jar). No separate FFmpeg installation, administrator access, PATH change or first-run download is needed. VClip extracts FFmpeg and ffprobe into a versioned directory under `%USERPROFILE%\.vclip\runtime` and verifies both against SHA-256 checksums. Allow a little extra time on first use. Clear any old manual FFmpeg override in F7 Settings to use the included pair.
   * **Standard builds** use external FFmpeg and ffprobe. Choose the matching file in the table above or the original [1.21.11 standard JAR](https://github.com/kingshadow2010/VClip/releases/download/v1.0.4/vclip-1.0.4.jar) for external tools on other platforms or your own FFmpeg installation. Follow the instructions below.
4. Enter a world and let the replay timer start. After the desired amount of gameplay, press F8. Find the video in **F7 → My Clips** or the instance's **clips** directory. The first clip can be shorter while the history fills. Click a thumbnail to launch your local MP4 player. The folder icon opens its location. The trash icon asks before permanently deleting the file.

### External FFmpeg and ffprobe (standard JAR only)

Use a trusted matching pair from [FFmpeg's download page](https://ffmpeg.org/download.html). Both programs must be executable and in the same directory. The Windows test used [Gyan's release essentials build](https://www.gyan.dev/ffmpeg/builds/), version 9.1. VClip needs H.264 with libx264 fallback, the h264_metadata and setts bitstream filters, the MP4 muxer, the color source, PNG thumbnails and AAC for audio.

An explicit **Settings → FFmpeg executable** must point to the full executable path. Clear it to use the bundled pair on Windows x64. Without bundled tools VClip searches in this order.

1. `vclip/bin/ffmpeg.exe` inside the game directory
2. `.vclip/bin/ffmpeg.exe` under your home directory
3. Absolute directories in PATH

On Unix-like systems omit the .exe extension. FFmpeg runs locally and is never downloaded by the mod. The standard JAR and source archive contain no FFmpeg binaries. See [native dependency and redistribution notes](docs/Compatibility.md#native-tools).

## Using the dashboard

* **Overview** shows the actual buffer, current encoder, estimated retained data, storage and local media. Capture freezes while this dashboard is open. **Save clip** saves the footage leading up to opening the dashboard. Its button changes to cancel while saving. Only one save can run at a time.
* **My Clips** searches filenames, sorts by date or size and displays previews fetched on a background worker. Refresh after changing files outside the game. Unreadable media can appear without a preview.
* **Recording → Reset timer after save** is on by default. A successful save starts the next clip at the first frame after the last saved frame. Turn it off to allow overlapping clips. Under memory pressure the timer conservatively shows the duration retained after a keyframe group expires. Increase **Performance → Buffer memory in MiB** if the timer stops below your target duration.
* **Recording** has 480p, 720p, 1080p, 1440p or custom even dimensions up to 3840 × 2160. Choose 24, 30, 48, 60 or 120 FPS. For 120 FPS use 480p, 720p or up to 921,600 custom pixels. Check **Performance → Frame pacing** for the number of pictures encoded in the last second of video. If the game, compositor or encoder cannot keep up, try 60 FPS. The presets cover 5–120 seconds. Custom duration accepts 1–300 seconds. Five quality presets scale with resolution and frame rate. Entering 0.5–100 Mbps selects custom bitrate. Compare the size estimate with available memory before applying.
* **Audio** starts off. On Windows choose **Game + desktop** to capture Minecraft and other apps playing through the default output without opening a microphone. Choose **Desktop + mic** only if you want to add your own voice. **Microphone** records the selected input alone. Mic monitoring played through your speakers or headphones is part of desktop sound. After changing the default output, restart the replay buffer. Old game and combined input settings reset to Off for privacy.
* **Performance** controls the live payload limit and software worker count. Automatic and Hardware try QSV, NVENC and AMF with a live probe, then fall back to libx264. Software goes directly to libx264. An encoder failure or a write blocked for more than four seconds can trigger a software restart at the selected target FPS. Toggling replay back on probes hardware again. Dimension travel preserves replay on the same play connection. Disconnecting clears the history. Capture gaps extend the previous picture until the next capture, so actual playback can have fewer frames than the target. Overview shows the target. Performance shows recent encoded FPS, submitted and encoded pictures, held time slots and dropped frames. The estimate excludes the encoder process, drivers and other allocations. One save can hold an additional snapshot.
* **Storage** accepts an absolute or game-relative folder, a filename pattern with `{date}` and `{time}`, a GiB quota and an age limit. VClip adds the extension and a number on collision. Zero disables a limit. Automatic cleanup requires confirmation and defaults off. All local MP4s count toward quota. Only unchanged VClip files with matching hidden receipts qualify for automatic deletion on a later save. Keep the small `.mp4.vclip` sidecars if using retention.
* **Settings** includes HUD, notices, their duration, key mappings, encoder diagnostics, retry, verbose logging and export/import through `config/vclip-transfer.json`. Import creates a draft, preserves the current FFmpeg path and disables audio and cleanup. Use **Apply changes** to persist a draft, or **Revert** to discard it. Scroll to reach lower settings. Text fields support Ctrl+A, Ctrl+C, Ctrl+V, Backspace, Enter and Escape.

Fresh settings use **720p30, Medium, 30 seconds, 96 MiB**, with audio and deletion off. Compatible legacy settings can override these defaults. First launch looks for `config/vclip.json`, then `config/clipx/config.json`, `config/clipx.json` and the home directory's `config/clipx/config.json`. Migration leaves the source untouched. A failed validation disables replay until corrected. Save changes to recording settings after saving any footage you want to keep, because the history restarts.

### Controls

Open **Options → Controls → Key Binds → VClip** or click **Keybinds** on the sidebar. Save defaults to F8 and Open VClip to F7. Toggle replay buffer and Cancel current save start unassigned. [Fabric key mappings](https://docs.fabricmc.net/1.21.11/develop/key-mappings) use Minecraft's own persistence. Assign unique keys and resolve any conflicts shown in Controls. Actions are ignored while another screen is accepting input. A cancel can stop a pending save until publication.

### Troubleshooting

* **Waiting for world or paused** — return to focused gameplay. A genuine game pause, resource overlay, minimization or loss of focus freezes the timeline. Changing worlds clears unsaved history. The final framebuffer includes the HUD, chat and visible game menus during unpaused play.
* **Encoder error** — verify both tools, open Settings, enable verbose logging and use Retry. Return to gameplay to start the probe. Look for VClip in `logs/latest.log`. Try Software if a driver fails.
* **VulkanMod (Windows)** — install VulkanMod separately on a supported GPU. VClip detects it and captures the Minecraft window through [FFmpeg gfxcapture](https://ffmpeg.org/ffmpeg-filters.html#gfxcapture). Use the bundled tools, keep the window visible and try windowed mode if capture stalls. Check **Performance → Frame source** for Windows Graphics Capture. Tested with VulkanMod 0.6.8 on Intel UHD driver 32.0.101.7095. See [compatibility notes](docs/Compatibility.md).
* **Short clip or uneven motion** — let the timer fill. Check the memory and pacing figures. Begin at 720p30, lower bitrate for longer clips or increase the memory limit. Selecting 1440p requires more than the default memory. Slower machines can use 480p24. A target FPS does not guarantee unique frames at that rate.
* **Storage full** — leave enough space for temporary files as well as the final MP4. Increase the quota or free space manually. After a hard crash, check hidden `.vclip-*` working folders with the client closed before removing any orphan files. Never rename a partial file as a completed video.

## Build and verify

Run Gradle 9.8.2 with JDK 25 and install a JDK 21 toolchain for the older releases. Fabric Loom 1.19.7 uses official mappings for 1.21 and 1.21.11 and the unobfuscated game for 26.x. The default target is 1.21.11. To build another target, run `./gradlew -Pmc=26.4 build` and replace 26.4 with an exact release from the table. Outputs go to `build/<mc>/libs/`. The Gradle adapter task generates client sources under the target build directory. Edit the original client code and gradle/ports.gradle together. Use the default target for the benchmark runner and bundled Windows build.

```powershell
$env:VCLIP_TEST_FFMPEG = (Resolve-Path '.\dist\install\vclip\bin\ffmpeg.exe').Path
.\gradlew.bat clean build
.\gradlew.bat runClient
```

For a standalone checkout, set VCLIP_TEST_FFMPEG to your installed FFmpeg instead. On Linux or macOS run `./gradlew clean build`. Without the variable the external codec tests are skipped. The normal development client uses `run` and the usual FFmpeg search paths. The test report is in `build/<mc>/reports/tests/test/index.html`.

Build each target sequentially in a shared checkout. After building all six, run `./gradle/verify-ports.ps1` from PowerShell to check the standard JARs and print SHA-256 hashes.
