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
