# Studio Phase 2 engineering checklist

Baseline b69f515, Fabric 1.21.11, Java 21. A code path is not evidence of runtime parity. Status below describes the starting branch. Verification and changes follow separately.

| Area | Verified previously or present in code | Gaps and risks |
|---|---|---|
| Isolation | FFmpeg processes, one pending seek, single proxy and async export, audio clock | Full surface conversion and upload for every frame, unconditional idle refresh, process contention, no matched frame-time trace. Dashboard explicitly pauses replay, including desktop. |
| UI | Seven tabs and an inspector, keyboard commands, library, real image previews | Four-button inspector, no compositing desk, resizing, mixer or timeline context menu. No evidence of simulated data. |
| Timeline | Frame grid, banked lanes, lock, mute, solo, hide, drag, cut, trim, roll, slip, slide, ripple delete, history | All remaining sources opened at once during playback and export. 24 parts, 32 lanes, one hour. No multi-select, groups, nesting, blade mode, waveforms or filmstrips. |
| Color | Non-destructive EQ, exposure, hue, shadows, highlights, RGB gains, white balance | Primary wheels, pivot, curves, selective hue, LUTs, bypass and scopes missing. Preview resolution changes pixel-based filters. |
| Effects and composite | Gaussian blur, grain, sharpen, distortion, pixelate, opacity, fades and layered overlays | No tracked mattes, keyer, blend modes, transition catalog, motion blur or shake. Dissolves require manual overlap. |
| Time and animation | Constant 50–200%, source-relative X/Y/gain points, three interpolations | No variable speed, hold, reverse, interpolation, custom easing, general automation or graph editor. |
| Audio | PCM monitor, multiple source tracks, pan, EQ, dynamics, echo, fades, final limiter | No independent import, meters, master controls, dedicated voice-over, ducking or reverb. Seeking restarts stateful filters. |
| Graphics | Photo editor can produce transparent images for timeline use | No native title clips, subtitle tracks, title templates or text animation. |
| Media | Indexed local MP4/PNG/JPEG, favorites, search, sort, metadata, optional disposable proxy, source fingerprint checks | No folder bins, external drag import, standalone audio, relinking or persistent proxy index. |
| Delivery | H.264 automatic/software, HEVC and AV1 software, MP4/AAC, profiles, progress, cancellation and safe publication | One job, no codec choice for audio, no long 4K soak. Windows command size risk. |
| Projects | Versioned local JSON, save as, atomic replacement, recovery, recent list | No template browser, recovery and media-change races need stress testing. |
| QA and release | Prior synthetic and in-game checks in Studio-verification.md | Missing simultaneous editing and replay measurements, matched baseline, desktop parity and long stress. Development branch only. |

## Implementation sequence

1. Measure matched frame intervals, isolate replay from screen state, reduce idle redraw and bound editor subprocess work. Preserve explicit privacy controls.
2. Build workspace tools and resizable display around the live monitor. Inspect real game captures.
3. Partition compositions by time and active inputs. Validate seeks, stream boundaries, final decode, history and project limits before expanding timelines.
4. Share grading, compositing, motion, audio and graphics operations across preview and final delivery with output assertions at each stage.
5. Exercise export jobs, stress performance and compatibility, then review the acceptance checklist before considering a release.

## Stage 1 implementation

Preview and export use independent FFmpeg processes. One control thread owns the decoder, one seek may wait, and the presenter reads the newest immutable frame. There is no socket server, cloud service or extra installed runtime. The client updates a separate small program texture during playback. The expensive application surface refreshes at four Hz during playback plus user input and state transitions. An idle movie editor stops refreshing after the tooltip delay. Fullscreen preview and dialogs still use the composed surface. Playback timing comes from PCM output when enabled, otherwise from the monotonic clock.

Performance preferences control preview edge and rate, software encoding threads, proxy CRF and file ceiling, Windows below-normal priority, permission for automatic hardware export and idle refresh. They apply to new sessions. The file limit is not a resident-memory limit. Windows CPU scheduling does not isolate the graphics driver or guarantee a frame rate.

**Replay privacy.** Record while editing is on by default. When replay is enabled, footage can contain the timeline, footage being edited, filenames and editor dialogs. Disable this in Performance for private editing. Desktop capture still needs explicit per-session consent. Other dashboard screens pause capture. A game-only replay records the rendered game window, including any visible editor. No hidden clean gameplay feed is produced.

### Reproducing the trial

Use an isolated run/bench instance with a VClip-benchmark world and a local 30-second VClip recording. Set VCLIP_TEST_FFMPEG to a full FFmpeg executable with sibling ffprobe. Run the gpu.ps1 sampler in src/bench/java/dev/vclip from the repository root, redirect output to a log and create phase-stop.flag after both trials to finish. Remove that flag before a rerun. Run Gradle runClient -Pbench -Pbare, then runClient -Pbench -Pmatched. Redirect logs separately. Run Python src/bench/report.py with the GPU trace and the two Minecraft logs. Never ship a benchmark build.

The bare build has the Fabric API and the trial entry point alone. HUD frame intervals are sampled in one world at 1280×720 with a fixed view, render distance 4, simulation distance 5, VSync off, cap 120, 20 seconds warm-up, then 14 seconds per state except full export jobs. Transitions have separate labels. Opening and closing work can spill into subsequent samples. The median is the reciprocal median frame interval. The 1% low is the reciprocal mean of the slowest 1% of intervals. Other columns are medians of approximately one-second samples. CPU is machine-normalized. Heap, working set and busiest individual GPU engine belong to the game PID only. System CPU includes external encoders and other apps. GPU activity is not total board load. The cap, background apps, caches and short duration limit comparisons.

### Stage 1 results

Measured on this Windows host before the layout change. The first bare run gave 119.93 median and 24.23 low but had no usable GPU trace. The repeat with counters is included below.

| Scenario | Frames | Median FPS | 1% low | Java CPU % | System CPU % | GPU engine % | Heap MiB | Working set MiB |
|---|---:|---:|---:|---:|---:|---:|---:|---:|
 | bare | 1604 | 119.69 | 29.01 | 32.8 | 47.5 | 49.3 | 400.0 | 1272.5 | 
 | idle | 1543 | 119.89 | 22.49 | 34.9 | 52.1 | 48.8 | 415.0 | 1272.0 | 
 | dashboard | 1121 | 118.29 | 5.89 | 45.0 | 62.4 | 62.1 | 464.0 | 1330.5 | 
 | paused | 1548 | 119.05 | 25.17 | 32.5 | 55.8 | 79.7 | 423.0 | 1338.0 | 
 | preview | 1385 | 116.16 | 16.39 | 36.9 | 75.3 | 80.3 | 473.0 | 1378.5 | 
 | export | 1325 | 118.45 | 22.43 | 31.9 | 88.2 | 46.1 | 494.0 | 1390.0 | 
 | capture | 1598 | 119.43 | 27.86 | 27.6 | 50.6 | 29.7 | 475.0 | 1375.5 | 
 | capture-preview | 1397 | 116.63 | 22.45 | 32.5 | 67.8 | 47.6 | 511.0 | 1429.0 | 
 | capture-export | 1662 | 117.87 | 21.50 | 37.1 | 97.9 | 45.7 | 502.0 | 1437.5 | 

The cap obscures throughput differences. The dashboard had severe frame-time spikes, and CPU headroom was very low during simultaneous export. This does not establish negligible overhead. Replay kept the same session through preview and export. Submission counts rose from 193 to 611, 1025 and 1515. The final ring count was 1513 with 32 held and 18 dropped. A 30-second, 900-frame recording and both exports passed full FFmpeg decode with -xerror. This test did not capture desktop or microphone.

## Studio workspace

The eight tabs include a compositing view for placement, opacity, fades, animated X/Y and adding layers. Click a thumbnail and choose a free destination lane to insert at the playhead. Drag either divider to resize the media bin and inspector. On narrow windows the bin is available in Media. Right-click a segment to select it, move the playhead and open precise edits. Existing project tools, original-source delivery, shortcuts and track controls are retained. The side panels have a fixed docking order. The Audio tab edits the selected source, with a multi-channel desk still pending.

These earlier Stage 2 captures are from the isolated test world. The monitor is showing footage recorded during the earlier editor trial. Use -Pbench -Pmatched -PstudioShots for the current visual checks. The current Composite inspector appears in Stage 5 below.

[Edit at 1280 × 720](media/studio-edit-720.png) · [Composite at 1920 × 1080](media/studio-composite-1080.png)

## Time-based decode and delivery

A project may contain 256 segments within one hour and 4 MiB of JSON. Playback and multi-batch delivery share one frame schedule. A batch owns a half-open time range. Its sample boundaries derive from the original clock, which avoids drift from rounding each cut separately. The player seeks directly to the requested range. Frames travel through local FFmpeg pipes and a single presenter. Inputs per batch limits each FFmpeg graph independently to 2–32 sources, default eight. Audio preview and video preview can each open one graph. Export can run concurrently. This is an input budget, not a system memory ceiling. Dense layers can require increasing the budget.

Short exports retain the single-process path. For longer compositions the worker mixes stereo 48 kHz PCM into a private temporary file in the output folder, then streams successive raw YUV batches into one MP4 encoder. This avoids a full raw-video spool, repeated lossy encoding and AAC priming at every cut. A one-hour mix needs about 659 MiB of free space in addition to the video. Temporary files are removed after normal completion, cancellation or handled errors. A killed JVM can leave temporary files.

Opening a new graph may cause a playback pause. Stateful filters such as echo and noise reduction can reset at batch boundaries. Very dense keyframes or unusually long Windows paths can still exceed the OS command limit. Nested sequences and a global editor memory cap remain open.

### Selection, groups and timeline detail

Source thumbnails share the library cache. A single cancellable FFmpeg worker decodes up to twelve visible sources in sequence. A 20 ms stereo peak envelope uses at most 180,000 bytes per hour of audio. Sixteen cached envelopes consume at most 2.75 MiB of peak data per editor. Closing the editor cancels analysis. A waveform failure has its own warning. The thumbnail identifies the source asset rather than a frame at the in-point.

Automated checks include planning 256 segments over one hour at seven output rates, round-trip JSON, 30-cut playback and MP4 decode, mute gaps, batch cancellation, group drag, lock and collision rejection, blade clicks, deleting the last clip and undoing it. The hour check covers scheduling, not an hour of real-time playback. Track groups link controls and clip groups link selection. Trims remain local. Nesting and multi-frame filmstrips remain open.

## Stage 4 · color

The color workspace uses a shared typed FFmpeg chain for preview and delivery. Controls include lift, gamma, gain, offset, pivoted contrast, black and white trims, three tint wheels and six hue sectors. RGB curves use three fixed input positions. These are display-referred corrections with no managed wide-gamut or HDR pipeline. Slider and wheel moves commit once on release. Numeric controls allow precise adjustments. Bypass affects only the current monitor selection.

The left scope samples the scaled output. A histogram, luma waveform, RGB parade and vectorscope reuse a single plot buffer. These are qualitative tools. Decimation, YUV conversion, monitor size and proxies can affect the readings.

3D LUTs come from a local inbox. The importer bounds file size and table dimensions, checks finite components and row count, then writes normalized data under a content-derived name. Only a fixed directory and 64 hexadecimal digits can enter the filter path. Project resolution verifies the managed file. Sources and user-supplied paths stay out of filter syntax. LUTs must travel with the project. The library does not remove managed files automatically.

Integration evidence covers preview, project persistence, bypass, grade reset, file validation and FFmpeg delivery. A 320 × 180 test-pattern frame changed by 29.28 mean absolute RGB levels after grading. The decoded H.264 output differed from the graded monitor by 0.23 levels on average. A separate black 2³ LUT survived a split, project reload and join and produced black samples in the monitor and decoded MP4. This is a small SDR sample, not a general color-accuracy guarantee.

### Captures in Minecraft 1.21.11

The benchmark instance opened a five-second forest recording. The tutorial and small replay counter are part of the source video. The first frame shows primaries at 1280 × 720. The second shows a midtone tint at 257 degrees and 21% strength after switching to 1920 × 1080.

![Color primaries and parade at 720p](media/studio-grade-720.png)

![Midtones wheel and parade at 1080p](media/studio-grade-1080.png)

## Stage 5 · effects, transitions and compositing

**Rendering path.** The inspector writes typed parameters into each immutable segment. Undo, project files, preview and export share the same values. LayerEffects builds a fixed FFmpeg graph. Color keying multiplies the existing alpha by the key matte. The shape, animated opacity and wipe multiply this result on the clip clock. Slide and shake use project placement. Screen and Multiply use neutral plates so the layer bounds and alpha are respected. Background blur operates on the layers already underneath the current one.

**Editing.** Effects and Composite use a common inspector with a browser on wide windows and a group selector at all sizes. Sliders render on release. A group reset also clears its automation. Presets use validated local names, bounded JSON and exclusive creation. They store just the in and out styles and durations. [Control guide](Studio-guide.md#composite-two-layers).

**What the tests measure.** A blue underlay and partially transparent red and green images make incorrect keying, direction or alpha visible. Tests save and reopen the project, seek the preview, export H.264, decode all 30 frames and compare selected pixels on the same frame. They cover four shapes, masking and opacity animation, keying, two non-default blends, edge transitions and preset persistence. A video test exercises a stack of texture effects. These are small deterministic SDR cases. They do not measure high-resolution throughput or guarantee a visual match for arbitrary source colors and resolutions.

**Limits and tradeoffs.**

- Custom geometry is a four-corner trapezoid with horizontal top and bottom edges. Use animated center and size to follow a subject manually. There is no freehand path editor or automatic object tracking.
- Trails use a temporal average of up to six decoded frames. They restart after a seek or a decoder batch change. There is no optical flow or motion-vector blur. Grain and noise may start at a different phase after seeking.
- Backdrop and glow use additional filter passes. Blur radii and RGB offsets are measured in render pixels. Judge them at final output size. Masks and zoom resample on CPU. Interactive throughput at 4K is unverified.
- Cross dissolves require overlapping lanes. Entry and exit durations also affect audio. The two layers need to be arranged manually. Complex grades, effects and many simultaneous layers can hit the platform command-line length limit.

### In-game review

Minecraft 1.21.11, Fabric, isolated benchmark world. Both lanes reference a local five-second replay. The second lane has a feathered ellipse, a smaller scale and a blurred backdrop. The screenshot at 1920 × 1080 uses the same 640 px monitor. The final frame shows glow and a two-pixel RGB shift. The earlier 720p and 1080p color examples above were captured before the new layer controls.

![Masked replay at 1280 × 720](media/studio-mask-720.png)

[Mask at 1920 × 1080](media/studio-mask-1080.png) · [Light and texture at 1920 × 1080](media/studio-effects-1080.png)

### Stage 5 verification

The offline clean build took 3 min 46 s. Of 69 tests, 67 passed and two opt-in Windows capture tests were skipped. A subsequent isolated window test passed with a 640 × 360 animated test window, a 120 FPS target, at least 360 buffered frames and an FFprobe count matching the finalized clip. Full-display capture and a live microphone were not exercised. The Fabric JAR passed ZIP integrity checks. It contains the layer renderer and excludes the benchmark harness and native executables.

Synthetic 720p replay input produced the following results. Timings include processing, not a count of distinct frames captured from a game.

| Target FPS | Encoder | Frames submitted / parsed | Elapsed |
|---|---|---|---|
| 30 | libx264 | 203 / 195 | 1.61 s |
| 60 | Quick Sync | 383 / 373 | 6.40 s |
| 120 | Quick Sync | 743 / 733 | 9.67 s |

The 120 FPS run fell behind real time. Two export tests previously timed out while Minecraft and the test suite competed for CPU and memory on this 8 GB host. Both passed at the original timeouts when run separately from the game. Concurrent export performance is still a risk. The earlier matched gameplay trial above predates the new compositing filters.

## Stage 6 · retiming and animation

**Edit → Speed & fades** opens a graph of speed against timeline time. The horizontal coordinate is seekable. A point menu supports locating, copying, moving and removing a key. The graph is cached by segment, property and size. The curve on each interval can be linear, ease in, ease out, smooth or custom cubic Bézier with two adjustable control heights. Trims and splits keep the keys in source time. The editor rejects a retime that collides with another segment.

The speed curve interpolates time stretch in source space. Integrating it yields a strictly increasing map that is inverted to seek and draw the waveform. The FFmpeg graph uses the same integral with a seek offset. Audio follows the average rate of each subinterval, using a bounded number of tempo commands on a separate Rubber Band filter per audible input. A 20 ms command offset accounts for short-window processing at 48 kHz. Constant-speed audio still uses `atempo`. A full build with `rubberband` is required for audible curves. This is an approximation. Very long segments and sharp changes need more testing.

The integration test creates four synchronized flashes and tones in four seconds of footage, applies the 200% → 50% → 200% preset and decodes both streams of the resulting MP4. The export contains 150 frames at 30 FPS. Times below are in seconds.

| Source | Calculated | Video | Audio |
|---|---|---|---|
| 0.5 | 0.2910 | 0.3000 | 0.2985 |
| 1.5 | 1.5410 | 1.5667 | 1.5482 |
| 2.5 | 3.4590 | 3.4667 | 3.4656 |
| 3.5 | 4.7090 | 4.7333 | 4.7157 |

The clean build took 3 min 23 s. 70 tests passed, and two opt-in Windows capture tests were skipped. The JAR passed ZIP integrity checks and contains the retiming engine. The largest measured separation was under 19 ms in this sample. The test also decoded the 90 frames following a two-second seek, checked three of them against the export, and separately verified a silent one-second frame hold in a four-second export. Unit tests cover the inverse mapping, curve bounds, point edits, locks, split and join, project reopen and collisions. Slow motion repeats available images.

The Minecraft 1.21.11 test world ran the editor at 1280 × 720 and 1920 × 1080. The capture below shows the slow-center preset applied to V2 with the feathered mask and backdrop blur from Stage 5.

![Speed graph in Minecraft at 1920 × 1080](media/studio-timing-1080.png)

### Layer animation

Scale, rotation in degrees, brightness, saturation and shake join the existing animation channels. The graph and renderer share source-anchored keys. A masked layer first rotates on a transparent canvas sized to its diagonal, then scales to the requested fraction of its peak size. Shake changes the overlay offset. Animated grading samples the local clip time, including after a seek. Static stills are repeated after grading. Stills with an animated grade repeat before grading so the effect can change per frame.

Each layer test writes and reopens the project, requests a preview at a selected frame, exports the full second at 30 FPS and decodes all 30 frames. Checks at particular pixels cover the midpoint of a half turn, two zoom positions, the combined transform, desaturation with rising brightness, and a shift revealing the lower layer. The animation build measured up to 21.5 ms between a flash and the corresponding tone. The earlier table records one run.

The clean animation build finished in 2 min 37 s with 73 tests passing and the two optional Windows capture tests skipped. A 0.2 s synthetic 3840 × 2160, 120 FPS H.264 source alternates black and grey on each frame. After a brightness ramp and software export at the same size and rate, ffprobe reported 120 FPS and FFmpeg decoded all 24 frames with the expected alternating pattern and a rising brightness envelope. This short offline check does not establish real-time recording performance. In Minecraft the Composite inspector's **Edit curve** shortcut opened Scale at 69% at the midpoint of the 47%–91% animation.

![Rotation inspector at the midpoint of a speed ramp in Minecraft 1.21.11](media/studio-motion-1080.png)

### Reverse playback

The timeline keeps a forward-moving edit clock and mirrors each requested source interval for backward playback. **Timing & presets → Reverse playback** preserves the selected range, existing keys and project duration. Trimming, splitting, seeking and freezing all use the same clock. The timeline labels the segment **REV** and samples the waveform in reverse order.

FFmpeg buffers a full input in its reverse filters. The scheduler therefore limits reverse work to two seconds of timeline time per window, with shorter seeks for a paused preview. Video is scaled to the peak required layer size and normalized to the job frame rate before reversal. The estimated aggregate YUV frame payload is capped at 160 MiB per window. This excludes codec, driver, filter and Java overhead. The scheduler rejects a frame that cannot fit, or a job exceeding 8,192 windows. Very large or fast exports can incur substantial process startup costs. Preview may pause at a boundary and filters with history can restart there.

The four-second test uses unequal white flashes with tones on opposite sides of a window boundary. At 320 × 180 and 30 FPS, all 120 decoded frame states and their corresponding audio checks matched the reversed pattern. Seven paused seeks, including the last frame, matched the export. The same clip with a 200% → 50% → 200% speed ramp produced 150 frames over five seconds. The tests verify the expected picture and tone states outside a 90 ms margin around changes in source time. Separate tests cover project round trips, reversed trims, split and join, a frame hold, the 4K/120 scheduling budget and continuous frame and sample counts at 17, 29, 59 and 119 FPS.

In Minecraft 1.21.11 the test opened **Timing & presets**, chose **Reverse playback** on V2 and sought to 1.562 s. The preview showed a rotated, masked overlay at 54% scale and the timeline carried the **REV** label. The source in this screenshot was silent. The automated audio checks use generated test tones.

![Reversed second layer over the original clip in Minecraft at 1920 × 1080](media/studio-reverse-1080.png)

### Reverse build checks

The clean development build for Minecraft 1.21.11 finished in 1 min 44 s. Of 77 tests, 75 passed, zero failed and two opt-in Windows capture tests were skipped. This run did not check live desktop or microphone capture. The remapped JAR passed a ZIP integrity check and included the reverse scheduler. It excluded the trial entry point and executables. The Minecraft menu test ran before the follow-up fix for fractional frame intervals. The final build exercised that fix in the scheduling tests.

| Generated 720p replay input | Encoder | Submitted / parsed at sample time | Feed and parse time | Verify and finalize |
|---|---|---|---|---|
| 30 FPS | libx264 | 203 / 195 | 1.21 s | 0.195 s |
| 60 FPS | Quick Sync | 383 / 375 | 2.10 s | 0.203 s |
| 120 FPS | Quick Sync | 743 / 734 | 4.26 s | 0.249 s |

These inputs are flat frames generated in memory with timestamps. A sample can include frames still inside the encoder. The differences do not measure dropped frames. The test omits game rendering and screen capture. For earlier in-game performance measurements, see Stage 1.

### Acceptance status

| Area | Evidence | Still open |
|---|---|---|
| Isolation and capture | Earlier matched trial, preview and export with active gameplay replay | Repeat after all changes, reduce dashboard stalls, desktop and live microphone checks |
| Workspace and timeline | Eight desks, movable dividers, precise edits, groups, waveforms, batched playback and delivery | Free docking, nesting, filmstrips, gapless batch switches, longer sessions |
| Color | Shared grading filters, scopes, local LUTs, bypass and decoded samples | Freely placed curves, high-resolution reference comparisons |
| Layers | Compositing, keying, masks, edge transitions and texture filters | Tracked paths, motion estimation, high-resolution load testing |
| Time and animation | Reverse playback, speed curves, frame holds, graph, custom easing and animation of position, masks, opacity, volume, scale, rotation, brightness, saturation and shake | Frame interpolation, more effect channels and title animation |
| Audio and titles | Source audio controls and stereo mix, image layers | Mixer, monitoring, separate audio imports, native title and subtitle tools |
| Delivery | Single-job export, cancellation, decoded samples | Queue, long exports, full regression run across supported setups and release preparation |

This branch is for development. Stage 6 is in progress. Stages 7–12 remain open. No public release should use this checklist as a sign-off.
