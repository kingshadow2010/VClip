package dev.vclip.encoder;

import dev.vclip.config.Settings;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;

/** Run against the actual release JAR with only Gson and a temporary user.home. */
public final class BundleSmoke {
    public static void main(String[] args) throws Exception {
        Path home = Path.of(System.getProperty("user.home")).toAbsolutePath();
        Tools tools = Tools.find(new Settings(), home);
        for (String executable : List.of(tools.ffmpeg(), tools.ffprobe())) {
            if (!Path.of(executable).startsWith(home.resolve(".vclip/runtime")))
                throw new AssertionError("Used an external binary: " + executable);
        }
        Path video = home.resolve("sample.mp4");
        run(tools.ffmpeg(), "-v", "error", "-y", "-f", "lavfi", "-i", "color=s=1280x720:r=30",
                "-frames:v", "30", "-c:v", "libx264", "-pix_fmt", "yuv420p", video.toString());
        var info = dev.vclip.storage.MediaInfo.probe(tools, video);
        if (!info.codec().equals("h264") || info.width() != 1280 || info.height() != 720
                || Math.abs(info.duration() - 1.0) > .01 || info.audio()) throw new AssertionError(info);
        System.out.println(info);
        run(tools.ffmpeg(), "-v", "error", "-xerror", "-i", video.toString(), "-f", "null", "-");
        run(tools.ffmpeg(), "-v", "error", "-y", "-i", video.toString(), "-frames:v", "1",
                "-vf", "scale=288:162:force_original_aspect_ratio=decrease,pad=288:162:(ow-iw)/2:(oh-ih)/2",
                home.resolve("thumbnail.png").toString());
        System.out.println("Bundled tools verified at " + tools.ffmpeg());
    }

    private static void run(String... command) throws Exception {
        Process process = new ProcessBuilder(command).inheritIO().start();
        if (!process.waitFor(45, TimeUnit.SECONDS)) {
            process.destroyForcibly();
            throw new AssertionError("Timed out: " + command[0]);
        }
        if (process.exitValue() != 0) throw new AssertionError(Arrays.toString(command));
    }
}
