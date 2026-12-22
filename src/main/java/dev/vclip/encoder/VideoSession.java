package dev.vclip.encoder;

import dev.vclip.buffer.ReplayRing;
import dev.vclip.capture.FrameQueue;
import dev.vclip.config.Settings;
import java.io.*;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/** One immutable stream configuration. Render code only touches frames. */
public final class VideoSession implements AutoCloseable {
    public final Settings cfg;
    public final String codec;
    public final Tools tools;
    public final ReplayRing ring;
    public final FrameQueue frames;
    public final String inputFormat;
    private final Process process;
    private final Thread writer, reader, errors;
    private final Processes.Tail tail = new Processes.Tail();
    private final AtomicReference<Throwable> failure = new AtomicReference<>();
    private volatile boolean closing, overloaded;
    private volatile long origin, submitted, repeated;
    private final WriteWatchdog watchdog = new WriteWatchdog();

    public VideoSession(Settings cfg, Tools tools, String codec) throws IOException {
        this(cfg, tools, codec, false);
    }

    public VideoSession(Settings cfg, Tools tools, String codec, boolean window) throws IOException {
        this.cfg = cfg;
        this.codec = codec;
        this.tools = tools;
        // Window capture converts before crossing either process pipe. GL reads packed BGRA.
        inputFormat = window ? (codec.equals("libx264") ? "yuv420p" : "nv12") : "bgra";
        frames = new FrameQueue(window ? cfg.width()*cfg.height()*3/2 : cfg.frameBytes());
        ring = new ReplayRing(cfg.fps, cfg.clipDurationSeconds, cfg.videoBudget());
        process = new ProcessBuilder(tools.command(cfg, codec, false, inputFormat)).start();
        errors = Processes.drain(process.getErrorStream(), tail);
        reader = Thread.ofPlatform().daemon().name("VClip H.264").start(() -> {
            try (InputStream in = process.getInputStream()) {
                new AccessUnits((data, key) -> {
                    ring.append(data, key);
                }).read(in);
                if (!closing) failure.compareAndSet(null, new IOException("Encoder stopped"));
            } catch (Exception e) { if (!closing) failure.compareAndSet(null,e); }
        });
        writer = Thread.ofPlatform().daemon().name("VClip frames").start(this::feed);
    }

    public static long slot(long nanos, long origin, int fps) {
        return Math.round((nanos - origin) * (double)fps / 1_000_000_000);
    }

    private void feed() {
        FrameQueue.Frame previous = null;
        try (OutputStream pipe = process.getOutputStream()) {
            while (!closing) {
                var frame = frames.poll();
                if (frame == null) continue;
                if (previous == null) origin = frame.nanos;
                long target = slot(frame.nanos, origin, cfg.fps);
                if (target < submitted) {
                    frames.dropped.increment();
                    frames.release(frame);
                    continue;
                }
                if (target - submitted > 2L * cfg.fps) {
                    overloaded = true;
                    throw new IOException("Capture interrupted for over two seconds");
                }
                while (submitted < target && !closing) {
                    send(pipe, previous);
                    repeated++;
                }
                if (closing) break;
                send(pipe, frame);
                if (previous != null) frames.release(previous);
                previous = frame;
            }
        } catch (Exception e) { if (!closing) failure.compareAndSet(null,e); }
    }

    private void send(OutputStream pipe, FrameQueue.Frame frame) throws IOException {
        watchdog.begin(System.nanoTime());
        try {
            pipe.write(frame.pixels);
            pipe.flush();
            submitted++;
        } finally {
            watchdog.finish();
        }
    }

    // One timer per pipe write. Catch-up can span many successful frames.
    static final class WriteWatchdog {
        private volatile long start;
        void begin(long now) { start = now; }
        void finish() { start = 0; }
        boolean stalled(long now) {
            long since = start;
            return since != 0 && now - since > TimeUnit.SECONDS.toNanos(4);
        }
    }

    public long submitted() { return submitted; }
    public long repeated() { return repeated; }
    public long origin() { return origin; }
    public boolean overloaded() { return overloaded; }
    public String error() {
        Throwable cause = failure.get();
        if (cause != null || !process.isAlive())
            return (cause == null ? "Encoder exited" : cause.toString()) + " " + tail;
        if (watchdog.stalled(System.nanoTime())) {
            overloaded = true;
            return "FFmpeg input stalled (" + codec + ")";
        }
        if (submitted > 2L*cfg.fps && (!ring.hasKeyframe() || submitted-ring.count()>3L*cfg.fps))
            return "No decodable IDR frames. Check bitrate and memory.";
        return null;
    }
    public ReplayRing.Snapshot snapshot() { return ring.snapshot(origin); }
    /** Let already captured PBO frames reach the encoder without including gameplay after the key press. */
    public ReplayRing.Snapshot snapshot(long requestedNs,boolean paused) throws InterruptedException {
        long end=1+(long)Math.floor((requestedNs-origin)*(double)cfg.fps/1e9);
        long deadline=System.nanoTime()+400_000_000L;
        while(!paused && !closing && ring.count()<end && System.nanoTime()<deadline) Thread.sleep(4);
        return ring.snapshot(origin,end);
    }

    @Override public void close() {
        closing = true;
        writer.interrupt();
        try {
            if (!process.waitFor(1200,TimeUnit.MILLISECONDS)) process.toHandle().destroyForcibly();
            writer.join(1000);
            reader.join(1000);
            errors.join(500);
        } catch (InterruptedException e) {
            process.toHandle().destroyForcibly();
            Thread.currentThread().interrupt();
        }
    }
}
