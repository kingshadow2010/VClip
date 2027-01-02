# VClip Studio guide

This guide covers **2.0.0-dev.1** on Fabric for Minecraft 1.21.11. Start with a separate game instance. Make a backup of any projects, settings and footage you bring into it. The development project format may change.

## Set up the media tools

Install the [development JAR and dependencies](../README.md#install-the-development-build). Obtain a full FFmpeg build from a trusted distributor listed on the [FFmpeg downloads page](https://ffmpeg.org/download.html). Use ffmpeg and ffprobe from the same build and keep them together. VClip launches these tools locally.

* On Windows the instance path is `vclip/bin/ffmpeg.exe` beside `vclip/bin/ffprobe.exe`. Omit the extension on Unix. A manual absolute path in **Settings → FFmpeg executable** takes priority. Pick the executable, then choose **Apply changes**.
* If a previous instance already has the small recording tools, leave them intact. Set the explicit path to a full build in another folder. A working recorder can still lack the filters needed for editing.
* Use a build with libx264, H.264 bitstream filters, MP4, AAC, PNG and JPEG, and standard video and audio filters. The editor probes a small composition before rendering. The [native tools notes](Compatibility.md#native-tools) cover the original recording distribution.

## Find your way around Home

Open **Home** with **F7**. The top bar shows replay status, your current save key, clip length and capture profile. Use the dropdowns to enable or disable replay, pick a duration or change resolution and frame rate. Choose **Apply changes** to save them. The replay meter shows how much recent footage is available to save. The replay timeline in the health panel counts time slots since this encoder session began, including held frames. Recent FPS counts encoded samples in the last second of the replay timeline. It can be lower than the requested rate. If Studio pauses capture these values describe the last recorded footage.

Use the sidebar button to pin labels open or collapse them when space allows. On narrow screens the icons stay accessible and hovering reveals their names.

**Recent media** combines screenshots and clips. Click a thumbnail to open it, or right-click for editing and file actions. Hover over a video to preview its opening seconds without sound. Click the star to add or remove a favorite. Select **Favorites** in the media type menu on Home or in the library. The magnifier searches by filename.

Use the shortcuts under **Recent media** to edit the latest video or image, reopen projects or adjust recording settings. The camera action closes Studio to capture the game. **Start replay** and **Stop replay** change your saved replay preference.

Click the sliders on Home to choose compact or expanded spacing, change the accent, hide or show widgets and move a visible widget to the top. Preferences and favorite paths are stored in the instance's `config/vclip-workspace.properties`. Moving a file outside VClip can break its favorite link. Activity uses local file timestamps and recent in-session renames.

Hover over the icons on the left for labels. Back and Forward restore the library type, search, sort and list or grid layout. Batch selection clears when switching collections.

## Record gameplay

**F7** opens the dashboard. **F8** saves recent gameplay. **F9** takes a screenshot. Assign the replay toggle and cancel-save controls in Minecraft's **Options → Controls**. Resolve key conflicts there. Settings persist after **Apply changes**. **Revert** discards the draft.

Enter a world and wait for the replay clock. Check **Record with Studio open** before opening private files or settings. By default, a successful save starts a fresh timer after the last saved frame. Disable **Recording → Reset timer after save** for overlapping clips. Leaving a server clears the live history.

* Begin at 720p30. Recording supports 480p through 1440p presets, custom even sizes up to 3840 × 2160, and a 1–300 second duration. 120 FPS is limited to 720p or fewer pixels. Compare actual encoded FPS and held frames in **Performance** when changing the target.
* **Automatic** probes hardware encoders. **Software** uses libx264. Raise memory cautiously if the retained time is too short. The configured limit covers the recording buffers. A save, the game, native processes and open editors can require additional memory.
* Changing the instance changes the default media location. In OneClient, use the active profile's game directory. Open a file's location from its **…** menu to check the path.

## Capture the desktop

On Windows, open **F7 → Recording**, then select **Minecraft only** at the top right. Choose **Desktop · primary monitor**, confirm **This session**, and choose **Apply changes**. The replay status menu at the top also has **Capture source**. Switching sources restarts the buffer. Save any footage you want to keep first.

* The primary monitor, cursor, other apps and notifications are visible in the recording. Windows may draw a capture border. A desktop label appears on the in-game HUD even if the usual timer is hidden. System audio and microphone are separate choices. F9 still captures Minecraft.
* Desktop replay runs while connected to a world, including when Minecraft is paused, minimized or unfocused. Studio capture follows the same preference. Return to gameplay to press your save key. It is a Minecraft keybinding, so other apps cannot trigger it.
* **No updates** means Windows has supplied no fresh desktop frames for five seconds. This can happen on an idle display. The saved video ends at the last encoded frame. If moving a window doesn’t restore capture, VClip checks for a stalled source and retries after a minute.
* To stop, disable replay or choose **Minecraft only** and apply. Disconnecting ends capture and clears the live buffer. Joining another world in the same client session resumes the selected source. Restarting Minecraft or importing a configuration resets video capture to Minecraft only.
* If you see **Desktop unavailable**, use a Windows FFmpeg build with the `gfxcapture` filter and `hmonitor` support. Check the executable under **Settings**, then use **Restart capture**. Desktop capture never enables a microphone.

## About and credits

Select the V logo or the information icon above the keybindings button. **About** shows the installed build, Minecraft target and creator credits. Select **qEthernxlz** (Minecraft IGN) or **king_shadow_20** (Discord) and press Ctrl+C to copy it.

## Choose what people hear

Audio starts **Off**. Choose a card under **Quick setup** or use the **Audio capture** menu. Review the input choices, then use **Apply changes**. On Windows, **Game + desktop** captures the default playback device. This includes browser audio, voice chat and any microphone monitoring sent to that device. It does not open a microphone input. To keep your voice out, disable mic monitoring in Windows and any headset software. Test a short recording before sharing it.

**Microphone** uses the selected input. **Desktop + mic** combines both. Set gains independently and check **Active inputs**. Restart replay after changing the Windows default playback device. The recorder mixes to mono AAC. Source separation cannot be recovered later. Timeline **Sound on** enables listening during playback and does not enable the recording microphone.

## Manage the library

| Content | Default path under the instance |
| --- | --- |
| Replay MP4 files | `clips/` |
| F9 screenshots | `screenshots/vclip/` |
| Exported copies | `vclip/exports/` |
| Video projects | `vclip/projects/` |
| Photo projects | `vclip/projects/photos/` |
| Settings | `config/vclip.json` |

Configure the first three directories in **Storage**. Keep them separate. To bring in your own material, copy supported MP4 or PNG/JPEG files into the corresponding folder, then **Refresh**. Search by filename, filter by type, sort by date or size and switch between the grid and list. In the list, each new date has a label. Use **Exports** and **Favorites** to narrow the results quickly. The **…** menu offers details, rename, open, location, edit and delete. **Select** enables batch favorites and deletion with confirmation. **Select page** acts on the visible page. Deleting media removes the original file permanently.

Projects reference their original footage and artwork. Keep those files in place. Renaming a referenced file, replacing it, or allowing replay cleanup to remove it can break a project. Keep cleanup off or work from copies without recorder receipts. The age and space rules apply to qualifying replay files. See [storage details](Stable-1.0.4.md#using-the-dashboard).

## Edit a screenshot

1. In **Storage**, choose PNG for lossless capture or JPEG for smaller files. Set **Longest edge** to 0 for native dimensions. A positive limit fits within that size without upscaling.
2. Capture with **F9**, open **Media library**, and choose **… → Edit image**. Drag across the image to crop. **Transform** includes proportional resize, quarter turns and flips.
3. Adjust exposure, brightness, contrast, saturation, warmth and tint. Use **Detail & depth** for sharpening, blur and vignette. Select **Original** to compare.
4. Under **Annotate**, choose a brush, highlight, eraser, region blur, shape, arrow, text or image. Drag to place a stroke or region. For text, enter the caption and click the image. The style controls accept an installed font family, size and six-digit RGB color.
5. **Save** keeps an editable photo project. **Export copy** renders from the source to a new PNG or JPEG. Choose **Transparent PNG · graphics only** for a title, sticker or watermark to place on video. Check the exported overlay against your footage before sharing.

## Cut a video

1. On an MP4 choose **… → Edit video**. Wait for metadata if the file was just added. The timeline starts at the current recording FPS. There is no fixed segment count. The project supports up to 128 markers and one hour. Performance → Inputs per batch limits how many sources open in each video or audio graph. The default is eight. Increase this for dense layers. Larger edits may pause briefly at batch changes. Allow up to 660 MiB for temporary audio on a one-hour export.
2. Click the ruler to seek. Right-click a segment for edits at that position. Drag the dividers to resize the panels. Use **+ Add** at the playhead to bring in another clip or image. Start with V1 for the base, V2 for an overlay and A1/A2 for independent audio from footage. A still starts at five seconds. Drag a segment to change placement. Segments on one lane cannot overlap. Use zoom, scroll and snapping for precise cuts.
3. **Tracks** switches between banks of four lanes. Add two video and two audio lanes per bank, up to 16 of each. Switching banks selects the first segment in that bank or clears selection. In **Cut → Precision edits**, use signed frame offsets for slip, slide, rolling a shared edge and fine trims. Ripple delete closes space on the selected lane only. Check neighboring material and track locks if the operation is rejected.
4. Select a segment. Use **Edit segment** for splitting, trimming at the playhead, duplicating, deleting or joining adjacent compatible ranges of the same source. **Extract audio** moves the sound to A1 and silences the original segment. Free that space first.
5. Use **Transform** for scale, position, flips, crop and quarter turns. Adjust color, gamma, blur, sharpening and vignette. Choose a speed from 50–200%. Fades use milliseconds. For a dissolve, overlap footage on different video lanes and fade the upper image. Adjust audio gain and noise reduction separately. Track controls include locking, visibility, muting and solo.
6. Open **Edit → Keyframes**. Choose the property above the graph. Click the graph to seek, then use **Set point** to choose a curve and enter the value. The curve applies from this point to the next. **Smooth S** eases both ends. For custom Bézier easing, enter the value followed by two control heights between 0 and 100. Horizontal handles stay at one third and two thirds of the interval.
7. **Color** adjusts light, tonal range, white balance, hue and RGB gains. **Effects** controls focus, light, texture, motion and transitions. **Composite** controls placement, opacity, blending, keying and masking. **Audio** adjusts level, balance, echo, dynamics, noise reduction and three EQ bands.
8. For repeated work on one video, select it and use **Media → Build preview proxy**. Choose 320, 640 or 960 px. Seeking cancels preparation. One temporary proxy up to 256 MiB is kept during the session. Use originals for final detail checks. Audio and exports always use original media.
9. Use 320 or 640 pixel preview and **Full** for a larger view. Preview is limited to 30 FPS and can lag on slower hardware. Frame stepping uses the timeline grid. Enable **Sound on** to hear the mix.
10. **Export** opens the MP4 settings. Choose H.264, HEVC (libx265) or AV1 (libaom-av1). Only H.264 offers automatic hardware selection. Select an output preset or even dimensions from 160 × 90 to 3840 × 2160, integer FPS from 1 to 120, a quality preset or bitrate, and AAC bitrate. Save the project to retain these output settings. The destination comes from **Storage**. Keep the editor open until the job completes. Progress includes a remaining-time estimate when enough frames have been processed. Cancel stops the job and removes its partial file. Refresh **Exports** to see finished copies.

| Shortcut | Action |
| --- | --- |
| Space | Play or pause video |
| Left / Right | Step a timeline frame |
| S / M | Split / add marker |
| Delete | Remove the selected segment |
| Ctrl+Z / Ctrl+Y | Undo / redo |
| Ctrl+S | Save the current project |
| Tab / Shift+Tab / Enter | Traverse and activate dashboard actions |

### Retime a clip

1. Select a video segment. Under **Edit → Speed & fades → Timing & presets**, try **Slow center**. The source starts at double speed, slows to half speed and accelerates again. Four seconds of footage become five. Make room on the same lane before slowing footage down.
2. Choose **Set point** to key a speed between 50% and 200%. Points follow source frames through trims and splits. Changing the curve can move the playhead and change the segment length. Presets and constant speed replace existing speed points. **Clear ramp** goes back to the underlying speed.
3. Click a point or use **Points** to find it, move or copy it to the playhead, or delete it. **Clear channel** removes just that property's animation. A segment holds up to 64 points, with at most 10 for speed and 16 per other channel.
4. For a still beat, place the playhead over moving footage. Choose **Timing & presets → Freeze frames at playhead** and enter a frame count. This replaces that many timeline frames with a silent hold. Later footage stays in place. Undo restores the original edit.
5. **Fade in** and **Fade out** in the same menu use milliseconds. Open **Keyframes** and use the menu above the graph to choose an animation channel. Video and image layers offer X, Y, scale, rotation, opacity, mask center and size, brightness, saturation and shake. Clips with sound also offer volume.
6. To animate a zoom and turn, set **Scale** to 50% at the start and 100% at the end. Switch to **Rotation** and set −15° and 0° at the same times. Pick **Ease out** on the first point to ease into the final position. The rotation angle turns the masked layer around its center. **Transform → Quarter turns** rotates the source before it fits the canvas.
7. Use **Edit curve** on an animated control in Color, Effects or Composite to jump to that property's graph. Color bypass temporarily removes brightness and saturation animation along with the rest of the grade. **Reset grade** clears those two channels permanently unless you undo. Other motion points stay in place.
8. Under **Timing & presets**, choose **Reverse playback** to play the selected interval of footage and its sound backward. The timeline shows **REV** and mirrors the waveform. **Play forward** switches back. Animation and speed points stay in timeline order. If flipping a trimmed clip would discard a key outside its current range, Studio asks you to undo the trim or remove that point first.

![A rotated video layer and its curve](media/studio-motion-1080.png)

For audible speed ramps, use an FFmpeg build with the `rubberband` filter. Check with `ffmpeg -filters` and set the path under **Settings**. Alternatively, mute the ramped track or choose constant speed. Slow motion repeats available frames. Optical interpolation remains open. Studio processes reverse footage in short sections. Large frames, high frame rates and multiple layers shorten those sections and can cause pauses during preview. Use a smaller preview size or lower the export resolution if you hit the frame budget.

### Work with several segments

Use **V** to select and drag, **A** to toggle clips in a selection, **B** to split at the clicked frame, **G** to group the selection and **Shift+G** to ungroup. The tool menu beside Sound has the same actions. Dragging and Delete affect the entire selection. Trim, blade, precision edits and the inspector operate on the primary segment. A blocked destination or locked lane rejects the entire drag. A clip group survives saving, reopening and splitting. Current selection is temporary.

Click a lane name to link its controls to another track. The next lock, mute or solo change affects all linked lanes. Video visibility is shared between linked video lanes. Unlink to edit independently.

Timeline pictures identify source footage. When the file has audio, the strip also shows pre-mix sample peaks aligned with source trims and speed. Up to twelve distinct sources on screen get details at a time. Silence draws no peaks. These are source previews, so volume edits and effects do not change the strip.

### Grade a video layer

1. Select a picture or video and open **Color**. Use the menu above the sliders to switch between primaries, light, tonal range, white balance, channels and vignette, RGB curves, hue sectors and three tint wheels. Drag to change a setting. Release to update the frame and save one undo step. Click a numeric value for exact input.
2. Each RGB curve has editable output values at 25%, 50% and 75% input. The endpoints stay fixed. The warm and cool controls target six color sectors. Drag a wheel away from its center to increase the tint. **Bypass** previews the selected layer without its grade. **Reset grade** removes its color adjustments and LUT. Undo restores them. Bypass never changes the export.
3. Choose **RGB parade**, **Histogram**, **Waveform** or **Vectorscope** above the left plot. These plots sample the composited preview, including other visible layers and any preview proxy. The histogram uses logarithmic counts. Use them as a guide, especially at lower preview resolutions.
4. To use a local preset, select **3D LUT → Open inbox**, copy a .cube file there and choose **Import**. The supported input is a 2–33 point RGB 3D table, up to 2 MiB, with a 0–1 domain. Import applies it before the other adjustments. **Library** reuses imported tables. **Remove** detaches one from the selected clip. Each list shows up to 256 files.
5. Back up the vclip/luts folder in the game working directory with your projects. Removing the original from the inbox is safe after import. Removing or changing a managed copy can prevent a project from opening. Restore that copy or reimport the unchanged original under the same name.

### Composite two layers

1. Place your background on V1 and an overlapping video or picture on V2. Select V2. Open **Composite → Placement** and reduce Scale for picture-in-picture. X and Y are offsets from the center in percent of the frame. Silence the upper track if you only want sound from V1.
2. In **Mask**, choose Rectangle, Ellipse, Diamond or Trapezoid. Size and rotate it, then use **Mask position** to move, expand or feather its edge. **Invert** reveals the outside. Trapezoid has four independent horizontal corner positions. Choose **Use shape** after editing those positions if another shape is active.
3. Use **Mask B** for a second shape. Choose **Intersect** to keep the overlap, **Union** to keep either shape or **Subtract B** to cut B out of the first shape. With only one mask on, that mask works by itself. Adjust **Mask B position** for offset, expansion, feather and inversion, or **Trapezoid B** for the four corners. B has separate position and size channels in the animation panel. Automatic tracking writes the first mask only.
4. To animate the cutout, use **Keyframes** to add mask position or size values at two different playhead positions. Use opacity points for a fade with a custom curve. Clear a property's points to use its static slider again. **Reset group** also clears the points on controls in that group.
5. **Blend & key** offers Normal, Screen and Multiply. Click **Key color** and enter an RGB hex value such as 00FF00. Increase Range to remove more nearby colors and Softness to smooth the edge. Range zero switches off keying. Check the lower layer is visible. The input alpha channel is retained.
6. Use the browser at left or the group menu above the right inspector. A dot means the group has edits. Drag the panel divider to resize. Move a slider and release to render, or click its number for an exact value. Undo reverses a group reset.

### Add texture and transitions

- **Effects → Focus & detail** adjusts blur, sharpening and pixelation. Backdrop softens the layers underneath the selected layer. Use a smaller upper image or a mask to see the background.
- **Light & texture** controls glow, RGB separation, film grain and noise. **Lens & motion** includes vignette, distortion, camera shake and frame trails. Trails mix adjacent frames of video. They need previous frames and are easiest to judge while playing. The vignette is shared with Color.
- **Transitions** is available in both Effects and Composite. Set Entrance or Exit, then adjust the duration in milliseconds. Zero switches off that edge. For a cross dissolve, overlap clips on two video lanes and fade in the upper clip over the overlap. Black fades the image to or from black. Wipe, Slide, Zoom and Blur animate the layer at its edges. The same durations also fade that clip's audio.
- **Presets → Save as new preset** keeps the two transition types and durations. Use **Apply preset** on a different segment to reuse them. Choose a new name each time. Presets are local to this installation. Save the project to keep the applied settings.

## Reopen and recover work

**Save as** creates a named copy. Use **Media library → Projects** to reopen a project. Photo entries have a Photo prefix. Both editors write a separate recovery copy after a quiet interval. After a crash, look for **Recovery** followed by a session identifier and save the recovered work under a new name. Recovery does not include source files.

## Troubleshooting

* **No replay or editor preview.** Check the FFmpeg and ffprobe pair, retry detection in Settings and inspect the status text. For a filter error, select a full build explicitly. If automatic encoding fails, test Software.
* **Stuttering video.** Check **Recording health** on Home. Compare recent FPS to the target and watch how **Dropped / held** changes during the same scene. Drops count pictures lost in the capture queue. Held slots extend the previous picture when a new one misses its deadline. A game or Java pause can cause a visible freeze even with zero drops. Increasing bitrate cannot recover those pictures.
* **Find the bottleneck.** Compare a short recording during normal play with one during preview or export. If only the second stutters, pause playback or export after playing. For persistent drops, check the active encoder, then try a lower capture resolution or target FPS. The [recording trials](Cloud-validation.md) include both game frame times and saved video timing.
* **No sound.** Confirm the source MP4 contains audio, check the recording mode and input count, then check segment volume, mute, solo and preview sound. Device permission and monitoring tests are still pending.
* **Missing media.** Restore the original file and modification time, point Storage to the correct folder and refresh. Studio checks the path, file size and timestamp. If the source changed, start a new edit from the replacement.
* **Failed export.** Check free space and write access, close other heavy encoding jobs, and try a shorter 720p software export. Keep originals and the project until the result plays correctly.
* **Controls hidden or unavailable.** Scroll the settings panel. Try a larger window. The smallest editor canvas checked with the automated renderer was 960 × 600.

## New Studio workflows on the development branch

### Continuous replay and manual takes

In a world, wait for the replay clock to start. Use F8 for the rolling window or use the recording control on Home to begin a longer take. A take starts on the next independently decodable keyframe. Stop it on Home and wait for the save notification. A take uses the live replay encoder and the chosen audio inputs. It needs working replay and sufficient disk space. It does not turn on desktop or microphone capture. The capture source, active encoder and dropped or repeated frames are available in Studio.

**Record with Studio open** includes the dashboard, editors and dialogs in the video. This is enabled by default for new settings. Turn it off before showing private material. Existing explicit preferences are respected. Open a separate test world before depending on this development build for important footage.

### Mix and record audio

Use the Audio workspace to bank through tracks. Select a fader position or enter a gain in dB. Set pan, mute, solo or bypass on individual tracks. The last strip controls the master. L and R measure preview output samples after limiting. A near-limit warning is a prompt to check gain. During audio preview, the narrow meter on each strip shows the peak across its channels after gain, effects and pan, before master limiting. Red indicates at least 0 dBFS within the last 0.9 seconds. Strip readings use 50 ms blocks and the playback clock. Muted or excluded tracks have no signal. They require FFmpeg with astats and ametadata. Playback can continue without strip readings on minimal builds or when the command would exceed the Windows length budget.

Choose **Add → Add audio → Open audio folder** and place regular WAV, FLAC, MP3 or M4A files in `vclip/projects/audio` under the game instance. Choose Add audio again to scan. Pick a file and an unlocked audio lane. The playhead sets its start. Keep the original file in place when reopening a project.

For narration, park the playhead at an empty position on an unlocked audio lane. Choose **Add → Record voice-over**, select a microphone and lane, and confirm recording. Preview stops. Speak, check the microphone level, then click the meter or choose **Stop voice-over**. The take ends at the next occupied region or timeline end. VClip writes mono 48 kHz WAV files to the audio folder. It keeps the take there even if the timeline changes. Reinsert it with Add audio if needed. An interrupted take may leave a `.partial` file with a checkpointed WAV header. Copy it to a new .wav filename and check playback before importing. Monitoring here is visual. No live sidetone is routed to speakers.

### Compound editing

Use Multi to select ungrouped parts. Choose **Make compound** in the timeline tool menu. Select a member and choose **Edit compound**. Edit in local time, then choose **Parent timeline** to return. Saving always writes the complete project. Undo and redo return to the parent. Ungroup separates the parts. This is one level of inline editing. The parent owns track controls, markers, timing and compositing order. Members occupy real parent lanes and conflicting edits are rejected. There are no external sequence links or circular references.

### Masks and motion

Enable a mask, place its centre over a distinct texture and choose **Track mask** in the segment menu. Choose a direction, then confirm replacing the two position curves. Click progress to cancel. Review the results and adjust mask X and Y keys by hand. Tracking estimates translation at 12 samples per second using reduced-resolution luminance. Small repeating textures, occlusions and abrupt motion can cause drift. Split difficult shots and track shorter stretches. It cannot infer camera rotation or scale.


For slow motion, set interpolation in the motion controls. Repeating frames is least expensive. Blending can leave double edges. Motion compensation estimates motion between frames and takes longer. VClip checks the installed FFmpeg minterpolate filter and logs any fallback to blending or repetition. Compare actual playback and a short exported range. A single paused seek displays the source sample without motion estimation.

### Titles and subtitles

Choose **Add → Titles & captions → New caption**. Enter a vertical bar between lines. Choose a video lane and keep space clear at the playhead. Drag a clip edge to retime it. Use the segment menu to edit words, font, size, weight, text color, outline, shadow, background, alignment, vertical position or fade. Use the existing layer transforms for motion and scale. Stack separate lanes for overlapping titles. Open **Style presets** for Subtitle, Headline, Lower third, Typewriter or the style of another title in this cut. **Typewriter** sets reveal time in milliseconds from 0 (off) to 60,000. Long titles group the reveal into at most 255 levels. **Entrance** applies a separate layer effect. The project embeds the text and style. Install the same fonts on another machine before rendering.

Use **Open subtitle folder** and place UTF-8 SRT files up to 2 MiB in `vclip/projects/subtitles`. Import them onto an available lane. Check timing, especially after retiming footage. Split and merge captions on the timeline. Export track to SRT preserves timing and text. Styling belongs to the project. Visible captions are burned into video exports.

### Export jobs

Review the output folder, codec, quality, dimensions, FPS and audio bitrate before queuing each MP4. Each job snapshots the cut. Keep the original files available until it finishes. The queue runs one job at a time with up to eight waiting jobs. Open **Queue and history** to inspect, prioritize or remove pending jobs, cancel the active render or retry from recent history. The queue is in memory for this session. Save the project before quitting. A hardware probe on one machine does not establish support on others.

### Recording and export under pressure

Newly captured files have a creation receipt. The media card can display **Recording** or **Replay** once the details load. Older and renamed clips can retain the generic clip badge. Renaming a managed recording removes it from automatic cleanup.

On Windows, delivery checks available system commit before each encode attempt and during long jobs. If it falls too low, the job stops and VClip tries to remove its temporary output. A lingering file lock can leave a hidden .part file. Check the game log for the original export error and any cleanup warning. The library ignores these partial files. Free memory, then choose **Retry** in the queue. This protects room for gameplay and recording, but sudden memory pressure and driver failures can still interrupt capture. If x264 specifically reports an allocation failure, VClip can retry with shorter lookahead. The codec, resolution, frame rate and requested bitrate stay the same. A shorter lookahead can affect compression efficiency.
