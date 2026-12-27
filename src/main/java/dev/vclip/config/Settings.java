package dev.vclip.config;

import com.google.gson.*;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Set;

/** Edited as a draft. Published copies are never mutated by the engine. */
public final class Settings {
    public static final Gson JSON = new GsonBuilder().setPrettyPrinting().create();
    public static final int VERSION = 2;
    public int version = VERSION;
    public boolean recordingEnabled = true, showHudIndicator = true, showNotifications = true, verbose;
    // Full-screen consent is limited to this client session, including during config imports.
    public transient boolean desktopCapture;
    public boolean recordEditor=true, editorSuspend=true, editorBackground=true, editorHardware=true;
    public int editorThreads=1, editorInputs=8, previewEdge=640, previewRate=24, proxyMiB=256, proxyCrf=21;
    public boolean resetAfterSave = true;
    public int clipDurationSeconds = 30, customWidth = 1280, customHeight = 720, fps = 30;
    public String resolution = "720p", quality = "medium", encoderType = "auto", ffmpeg = "";
    public double bitrateMbps = 5;
    public int memoryMiB = 96, threads = 2, noticeSeconds = 4;
    public String audioMode = "off", microphone = "";
    public int micGain = 100, gameGain = 100;
    public String outputDirectory = "clips", filename = "VClip-{date}-{time}";
    public String screenshotDirectory="screenshots/vclip",shotFormat="png",exportDirectory="vclip/exports";
    public int shotEdge, jpegQuality=95;
    public long maxStorageBytes;
    public boolean cleanup;
    public int retentionDays;

    public int width() {
        return switch (resolution) {
            case "480p" -> 854; case "720p" -> 1280; case "1080p" -> 1920;
            case "1440p" -> 2560; default -> customWidth;
        };
    }
    public int height() {
        return resolution.equals("custom") ? customHeight : Integer.parseInt(resolution.replace("p", ""));
    }
    public int kbps() {
        double rate = switch (quality) {
            case "very_low" -> 1.5; case "low" -> 3; case "high" -> 8; case "ultra" -> 12;
            default -> 5;
        };
        if (quality.equals("custom")) return (int)Math.round(bitrateMbps * 1000);
        return (int)Math.clamp(Math.round(rate * 1000 * width() * height() / 921600.0
                * Math.sqrt(fps / 30.0)), 500, 100000);
    }
    public boolean mic() { return audioMode.equals("mic") || audioMode.equals("desktop_mic"); }
    public boolean game() { return audioMode.equals("desktop") || audioMode.equals("desktop_mic"); }
    public int audioTracks() { return (mic() ? 1 : 0) + (game() ? 1 : 0); }
    public int frameBytes() { return width() * height() * 4; }
    public long audioBytes() { return (long)audioTracks() * (clipDurationSeconds + 3) * 96000; }
    // Three PBOs, one renderbuffer, three Java input frames. Save holds at most
    // one extra immutable snapshot of the compressed/PCM history.
    public long fixedBytes() { return 7L * frameBytes() + audioBytes(); }
    public long videoBudget() { return memoryMiB * 1048576L - fixedBytes(); }
    public long estimate() { return (kbps() + (audioTracks() == 0 ? 0 : 128)) * 125L * clipDurationSeconds; }
    public Path folder(Path game) {
        String path = outputDirectory;
        if (path.startsWith("~/") || path.startsWith("~\\")) path = System.getProperty("user.home") + path.substring(1);
        return game.resolve(path).toAbsolutePath().normalize();
    }
    public Settings copy() {
        Settings result=JSON.fromJson(JSON.toJson(this), Settings.class);
        result.desktopCapture=desktopCapture;
        return result;
    }
    public String captureKey() {
        return String.join("|", String.valueOf(recordingEnabled), ""+desktopCapture, width()+"x"+height(), ""+fps, ""+kbps(),
                ""+clipDurationSeconds, encoderType, ffmpeg, ""+memoryMiB, ""+threads, audioMode, microphone,
                ""+micGain, ""+gameGain);
    }
    public Settings validate() {
        check(version == VERSION, "Unsupported settings version");
        resolution = choice(resolution, "480p","720p","1080p","1440p","custom");
        quality = choice(quality, "very_low","low","medium","high","ultra","custom");
        encoderType = choice(encoderType, "auto","hardware","software");
        audioMode = choice(audioMode, "off","mic","desktop","desktop_mic");
        check(Set.of(24,30,48,60,120).contains(fps), "Choose 24, 30, 48, 60 or 120 FPS");
        check(fps!=120 || (long)width()*height()<=1280*720, "120 FPS requires 720p or lower");
        check(clipDurationSeconds >= 1 && clipDurationSeconds <= 300, "Duration must be 1–300 seconds");
        check(customWidth >= 160 && customWidth <= 3840 && customHeight >= 90 && customHeight <= 2160
            && (customWidth | customHeight) % 2 == 0, "Use even dimensions from 160×90 to 3840×2160");
        check(bitrateMbps >= .5 && bitrateMbps <= 100, "Bitrate must be 0.5–100 Mbps");
        check(memoryMiB >= 32 && memoryMiB <= 1024 && videoBudget() >= 8L * 1048576,
            "Increase memory to at least " + Math.max(32, 8 + (fixedBytes()+1048575)/1048576) + " MiB (max 1024)");
        check(editorInputs>=2&&editorInputs<=32, "Select 2 to 32 inputs per batch");
        check(editorThreads>=1&&editorThreads<=4, "Select 1 to 4 editor threads");
        check(previewEdge>=240&&previewEdge<=1280&&previewEdge%2==0,"Choose an even preview edge from 240 to 1280");
        check(previewRate>=8&&previewRate<=30, "Choose 8 to 30 preview FPS");
        check(proxyMiB>=32&&proxyMiB<=2048&&proxyCrf>=14&&proxyCrf<=32,"Invalid proxy size or quality");
        check(threads >= 1 && threads <= 8, "Use 1–8 software threads");
        check(noticeSeconds >= 1 && noticeSeconds <= 30, "Notifications last 1–30 seconds");
        check(micGain >= 0 && micGain <= 200 && gameGain >= 0 && gameGain <= 200, "Gain must be 0–200%");
        check(microphone != null && ffmpeg != null, "Missing device or FFmpeg setting");
        check(outputDirectory != null && !outputDirectory.isBlank(), "Enter a clips folder");
        Path.of(outputDirectory);
        check(screenshotDirectory!=null&&!screenshotDirectory.isBlank()&&exportDirectory!=null&&!exportDirectory.isBlank(),"Choose media folders");
        Path.of(screenshotDirectory);
        Path.of(exportDirectory);
        shotFormat=choice(shotFormat,"png","jpeg");
        check(shotEdge==0||(shotEdge>=320&&shotEdge<=8192),"Choose 0 or 320–8192 pixels for screenshots");
        check(jpegQuality>=1&&jpegQuality<=100,"JPEG quality must be 1–100");
        if (!ffmpeg.isBlank()) check(Path.of(ffmpeg).isAbsolute(), "Use an absolute FFmpeg path");
        check(filename != null && filename.length() <= 90 && !filename.isBlank() &&
            filename.replace("{date}","").replace("{time}","").matches("[\\p{L}\\p{N} _()-]*"),
            "Use letters, numbers, spaces, _ - ( ) {date} or {time}");
        check(maxStorageBytes >= 0 && retentionDays >= 0 && retentionDays <= 3650, "Invalid storage limits");
        check(!cleanup || maxStorageBytes > 0 || retentionDays > 0, "Set a size or age limit first");
        return this;
    }
    private static String choice(String v, String... choices) {
        if (v != null) for (String c : choices) if (c.equals(v.toLowerCase(Locale.ROOT))) return c;
        throw new IllegalArgumentException("Unsupported option: " + v);
    }
    private static void check(boolean valid, String message) {
        if (!valid) throw new IllegalArgumentException(message);
    }
}
