# Changelog

## 2.0.0-dev.1 · in development

* Home now puts recent recordings and screenshots beside live replay and storage details. Navigate with the left icon bar and change capture settings in the top bar.
* Windows desktop replay can capture the primary display during a play session after explicit confirmation. Minecraft-only remains the default.
* About displays build information and creator credits for qEthernxlz (Discord king_shadow_20).
* Wait for thumbnail workers and interrupted media processes to release their handles at shutdown.
* Keyboard focus and a shared media library with list and grid views, search, type filters, metadata, rename and confirmed batch deletion.
* F9 captures a PNG or JPEG independently of replay. New screenshot and export locations are configurable in Storage.
* Photo projects preserve transforms, color edits, annotations and the identity of referenced images. Render a copy or a transparent artwork layer.
* Multitrack projects support compound edits, animated transforms, masks, LUTs, retiming, titles and subtitles. The mixer includes channel controls, meters and voice-over. Queue H.264, HEVC or AV1 exports with a compatible full FFmpeg build.
* Fixed replay timing for regular frame gaps on older FFmpeg builds and avoided truncating audio while collecting meter readings.
* Added per-version rendering adapters, packaged-client trials, metadata checks and checksums. See the [test matrix](docs/Production-audit.md) before choosing a build.
* Local named saves, autosave recovery, output collision checks, a capture cleanup fix and safer dashboard resizing.

See [current limits and remaining work](docs/2.0-release.md) before testing. No stable 2.0 build has been published.

## 1.0.4

See the [published release](https://github.com/kingshadow2010/VClip/releases/tag/v1.0.4) and [recorder documentation](docs/Stable-1.0.4.md).
