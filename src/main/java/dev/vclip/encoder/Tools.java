package dev.vclip.encoder;

import dev.vclip.config.Settings;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;

public record Tools(String ffmpeg, String ffprobe) {
    private static final String EXT = System.getProperty("os.name").startsWith("Windows") ? ".exe" : "";
    public static Tools find(Settings cfg, Path game) throws IOException {
        List<Path> paths = new ArrayList<>();
        if (!cfg.ffmpeg.isBlank()) paths.add(Path.of(cfg.ffmpeg));
        else {
            if (EXT.equals(".exe") && BundledTools.available()) return BundledTools.install();
            paths.add(game.resolve("vclip/bin/ffmpeg"+EXT));
            paths.add(Path.of(System.getProperty("user.home"),".vclip","bin","ffmpeg"+EXT));
            for (String dir : System.getenv().getOrDefault("PATH","").split(java.io.File.pathSeparator)) {
                try {
                    Path folder = Path.of(dir.replace("\"",""));
                    if (folder.isAbsolute()) paths.add(folder.resolve("ffmpeg"+EXT));
                } catch (InvalidPathException ignored) { /* Skip malformed PATH components. */ }
            }
        }
        for (Path path : paths) {
            Path probe = path.resolveSibling("ffprobe"+EXT);
            if (Files.isRegularFile(path) && Files.isExecutable(path) &&
                    Files.isRegularFile(probe) && Files.isExecutable(probe))
                return new Tools(path.toAbsolutePath().toString(), probe.toAbsolutePath().toString());
        }
        throw new IOException("Install FFmpeg + ffprobe together or set the path in Settings");
    }

    List<String> command(Settings cfg, String encoder, boolean probe, String inputFormat) {
        List<String> cmd = new ArrayList<>(List.of(ffmpeg,"-hide_banner","-loglevel","error","-nostdin",
                "-filter_threads","1"));
        String dim = cfg.width()+"x"+cfg.height(), fps = ""+cfg.fps;
        if (probe) Collections.addAll(cmd,"-f","lavfi","-i","color=s="+dim+":r="+fps,"-frames:v","3");
        else Collections.addAll(cmd,"-probesize","32","-analyzeduration","0","-threads","1","-f","rawvideo","-pix_fmt",inputFormat,"-s:v",dim,"-framerate",fps,"-i","pipe:0");
        boolean cpu = encoder.equals("libx264");
        Collections.addAll(cmd,"-an","-c:v",encoder,"-pix_fmt",cpu ? "yuv420p":"nv12",
                "-b:v",cfg.kbps()+"k","-g",fps,"-bf","0");
        switch (encoder) {
            case "libx264" -> Collections.addAll(cmd,"-preset","ultrafast","-tune","zerolatency",
                    "-threads",""+cfg.threads,"-x264-params","repeat-headers=1:scenecut=0");
            case "h264_qsv" -> Collections.addAll(cmd,"-preset","veryfast","-async_depth","1","-idr_interval","0");
            case "h264_nvenc" -> Collections.addAll(cmd,"-preset","p2","-tune","ull","-zerolatency","1");
            case "h264_amf" -> Collections.addAll(cmd,"-usage","ultralowlatency","-quality","speed");
            default -> throw new IllegalArgumentException("Unknown encoder");
        }
        if (!probe && primes(encoder)) {
            // The first real picture must start a fresh GOP with its own headers.
            if (encoder.equals("h264_qsv")) Collections.addAll(cmd,"-forced_idr","1");
            Collections.addAll(cmd,"-force_key_frames","expr:lte(n,"+VideoSession.PRIMER_FRAMES+")");
        }
        Collections.addAll(cmd,"-bsf:v","h264_metadata=aud=insert","-flush_packets","1","-f",probe?"null":"h264","pipe:1");
        return cmd;
    }

    static boolean primes(String encoder) {
        return encoder.equals("h264_qsv") || encoder.equals("libx264");
    }

    private static List<String> candidates(Settings cfg, boolean cpuOnly) {
        return cpuOnly || cfg.encoderType.equals("software") ? List.of("libx264")
                : List.of("h264_qsv","h264_nvenc","h264_amf","libx264");
    }

    public String select(Settings cfg, boolean cpuOnly, java.util.function.Consumer<String> diagnostics)
            throws IOException, InterruptedException {
        for (String encoder : candidates(cfg,cpuOnly)) {
            try {
                Processes.run(command(cfg, encoder, true, "bgra"), 10);
                return encoder;
            } catch (IOException ex) {
                diagnostics.accept(encoder + ": " + ex.getMessage());
                if (encoder.equals("libx264")) throw ex;
            }
        }
        throw new IOException("No usable H.264 encoder");
    }

    public VideoSession start(Settings cfg, boolean cpuOnly, boolean window, java.util.function.Consumer<String> diagnostics)
            throws IOException, InterruptedException {
        for (String encoder : candidates(cfg,cpuOnly)) {
            try {
                // Avoid allocating a full capture queue for each unavailable GPU.
                if (!encoder.equals("libx264")) Processes.run(command(cfg, encoder, true, "bgra"), 10);
                return new VideoSession(cfg,this,encoder,window);
            } catch (IOException ex) {
                if (Thread.currentThread().isInterrupted()) throw new InterruptedException("Encoder startup cancelled");
                diagnostics.accept(encoder + ": " + ex.getMessage());
                if (encoder.equals("libx264")) throw ex;
            }
        }
        throw new IOException("No usable H.264 encoder");
    }
}
