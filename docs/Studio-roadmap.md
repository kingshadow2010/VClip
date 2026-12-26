# VClip Studio · 2.0 development

Base commit 19802d4 on main. The 1.21.11 build uses official mappings, Java 21 bytecode, Loader 0.20.1 and API 0.141.7. Loom runs under JDK 25 on this workstation. Preserve the pins. The 1.21 and 26.x ports rewrite client sources at build time and require separate checks.

## Audit and decisions

* Keep the guarded Fabric initializer, Controls mappings, presentation hook, triple PBO readback, window capture path and replay engine. The encoder writes H.264 access units into a byte and time bounded ring. Save snapshots retain a preceding keyframe. The muxer verifies a temporary MP4 before publication. Keep the gameplay clock separate from editor time.
* Keep the audio clock, WASAPI playback and opt-in Java Sound mic. Current mono mixdown cannot recover isolated voices later. Desktop loopback includes all sounds on the selected output. Never enable new recording sources during migration.
* Keep staged JSON edits, the Java2D canvas, cached texture and reverse-order hit map. Add keyboard focus, shared typography and responsive controls. Existing dialogs repeatedly measure long strings and pointer-only choices limit accessibility.
* Library discovery and previews share one bounded worker. Missing tools leave previews pending, rejected work can strand a pending key, and per-frame sorting runs on the UI thread. Separate discovery, filtering and bounded preview work. Keep replay quota and receipt-based retention isolated from originals, images and exports.
* Bundled Windows FFmpeg supports very few filters. Use Java image processing and probe actual capabilities before video edits. Never invoke project-supplied commands or filters. User media stays local. Cap decode dimensions, queues and history. Write derived files under unique names.
* Baseline tests cover replay timing, failures, migration, retention, muxing and GUI interactions. The optional benchmark can launch a development game and create a world. Use an isolated run directory. No player profile changes.

## Sequence and acceptance gates

1. Audit sources, Gradle, ports, native build, tests and docs. Run a clean offline baseline including real FFmpeg integration.
2. Modernize the shell, overview, dialogs and preference controls with shared tokens. Verify small and wide layouts, keyboard paths, apply and revert.
3. Add independent one-shot screenshots and a unified media index. Verify orientation, collision protection, search, metadata, batch actions and isolation from replay cleanup.
4. Add a non-destructive still workflow with bounded previews, adjustments, annotations, history and full-size export. Test transforms and source preservation.
5. Add a versioned project store, timeline model, decoder, seeking and playback. Test time arithmetic, missing sources and recovery.
6. Implement track editing, effects, audio and export jobs. Gate controls on capabilities. Verify cancellation, duration, synchronization and playback with real media.
7. Integrate lifecycle, shortcuts, audio routing and diagnostics. Test shutdown, world changes and recording during edits.
8. Profile CPU, memory, render cadence and encoder throughput. Compare to the same hardware and scenes with capture off. Check renderer and game targets independently.
9. Exercise every shipped control and failure path. Run clean builds and in-game smoke tests. Record gaps and measured results.
10. Prepare guides, actual screenshots, dependency metadata, changelog and checksummed artifacts. Keep development builds separate from public releases until all gates pass.

Compile and run relevant tests after each change set. Never publish a work-in-progress build as 2.0.

* Stage 3 compiled the client and benchmark runner. Four interface tests and three media tests passed, including PNG orientation and exact RGB values, JPEG dimensions, malformed data, changed-file batch protection, duplicate names and v2 configuration defaults. The initial F6 binding uses the game's own framebuffer capture API. Game-level verification is tracked separately.

## Verification journal

* Baseline clean build passed with 20 tests and one optional Windows capture test skipped. Three software/encoder integration outputs were finalized. See the test runner output for exact timings.
* Stage 2 build and all four StudioTest cases passed. The suite exercises settings, resizing at 960×600, keyboard navigation, clip actions and draft recovery. The dashboard uses a segmented replay clock with current session settings. Tab and Shift+Tab traverse visible actions. Enter activates them. Test renders go to build/review. The first overview render was inspected at 1280×720.

* Stage 3 follow-up in an isolated Minecraft 1.21.11 development world found F6 already occupied by debug options. The default screenshot key is now F9. VClip rejected the conflicting binding correctly. The software benchmark saved 30 seconds at the 720p30 target in 834 ms and 5 seconds at the 720p60 target in 1432 ms. Sampled game cadence during saves was 93.6 and 36.9 FPS respectively. Both H.264 MP4s decoded through FFmpeg with -xerror and no errors. The files have variable frame timing and held frames. Neither a sustained 60 FPS claim nor an audio test can be inferred.
* Stage 4 added a still editor. In the media library use the ellipsis on a screenshot, then Edit image. Drag a crop box, select a transform or adjustment, or select Annotate and drag on the image. Text uses a click. Ctrl+Z and Ctrl+Y traverse up to 128 actions. Original switches to the untouched image. Export copy renders from the full-size original to PNG or JPEG under the configured export folder. Two image tests and four interface tests passed. Photo project persistence followed in stage 7. WebP and perspective correction remain open.

* The isolated second game run passed on Java 21 and Minecraft 1.21.11. F9 saved a 1280×720 PNG with recording disabled. Reviewed the actual capture and its library thumbnail with two playable video entries. Vanilla tutorial notifications may cover the top right of the dashboard.
* Stage 5 model tests passed for all five FPS timebases, non-overlap, locking, source ranges, history branching, recovery replacement, duplicate project protection and missing or changed media. Format v1 stores an immutable edit list and markers in units of 1/120000 second. Projects reference known library media. A renamed or modified source is rejected. Recovery is local, and a recovery copy should be saved under a new project name.

* Stage 5 decoder and stage 6 renderer passed two integration tests using a full local FFmpeg installation. An actual 640×360 H.264 fixture with a 48 kHz test tone was split and layered with rotated, scaled footage, a fade and a retimed lower-volume audio track. The tests sought, played a one-second preview, exported H.264/AAC, checked duration and audio presence and decoded the complete output. A second test cancelled during encoding and checked for residue. Set VCLIP_EDIT_FFMPEG to a full FFmpeg executable with sibling ffprobe to repeat these tests. The minimal capture distribution lacks the filter graph required for video editing.

* Stage 6 workspace integration passed with copies of the isolated benchmark PNG and 5-second gameplay MP4. The test used the real dashboard controls for a crop and undo, split the movie, dragged the second range to V2, exercised undo and redo, marked the timeline, saved a named project, exported a playable-format MP4 and reopened the saved project through the library. Inspected renders at 960×600 and 1280×720. This ran against the dashboard renderer, not in a running game.

* Stage 7 added opt-in sound for timeline playback and separated texture replacement from closing an editor on resize. Three FFmpeg tests and the real-media workspace test passed, including a PCM seek, checking signal amplitude and checking mute. Physical speakers and device hotplug have not been tested.

* A third game run with full FFmpeg opened the photo and video editors from Media library in the live singleplayer client. Verified actual pixels in the two preview panes and a clean game shutdown. Added editable photo project files under vclip/projects/photos. The first expanded workspace test caught the monitor reporting ready before publishing its frame. Fixed the order under a short lock and reran the workspace, photo, timeline and renderer suites. All ten cases passed, including photo autosave, overlay identity, reopening a crop, video and image project selection, and unsupported schema rejection.

* Stage 7 continued. PNG and JPEG layers on both video tracks use the same transform and fade controls as footage. The photo workspace can export a transparent graphics-only PNG for titles, captions and branding. Added bitrate presets and an export time estimate. Nine targeted tests passed, including transparency in the preview and pixel sampling of an exported MP4 at a known presentation time.

## Developer notes

* Minecraft owns key mappings and texture lifetime. The only normal client entry point remains VClip. The separate benchmark runner is opt-in and never belongs in a distributed JAR. Keep GL work on the render thread and media encoding off it.
* StillCapture takes a single screenshot through Minecraft. Pictures performs worker-side image validation, scaling and publication. Catalog merges local media. Library uses separate bounded queues for indexing and previews. Only Storage handles the recorder's retention receipts.
* The dashboard renders the active workspace into a Java2D canvas. PhotoSession replays normalized commands for smaller previews and full-resolution output. PhotoProject records source identities. VideoSession owns a snapshot history and delegates frame delivery to Monitor. Closing an editor closes its workers and processes.
* Cut uses integer ticks, four fixed lanes and validated typed parameters. Composition builds filter graphs from these parameters. User-supplied strings never become filter expressions. Monitor and MovieExport share the graph. Sound preview has its own PCM reader and local device clock. Preview resolution and rate limits do not constrain export settings.
* Projects stores schema v1 JSON under a validated file name. Read current versions strictly. Before changing schema, add fixtures and an explicit migration. A recovery entry is session-specific. Save a named copy before retiring a recovery.
* Stage 8 through 10 work so far includes the [measured gameplay sample and clean build](Studio-verification.md), a [usage guide](Studio-guide.md), in-game captures and [distribution notes](2.0-release.md). The work on this branch remains a development checkpoint. The release checklist tracks missing functionality, compatibility tests and packaging gates.
