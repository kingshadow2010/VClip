package dev.vclip.encoder;

import dev.vclip.buffer.ReplayRing;
import dev.vclip.capture.FrameQueue;
import dev.vclip.config.Settings;
import java.io.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/** One immutable stream configuration. Render code only touches frames. */
public final class VideoSession implements AutoCloseable {
    static final int PRIMER_FRAMES = 3;
    private final CountDownLatch ready;
    public final Settings cfg;
    public final String codec;
    public final Tools tools;
    public final ReplayRing ring;
    public final FrameQueue frames;
    public final String inputFormat;
    // All encoders run without B frames. Each access unit consumes one capture timestamp.
    private record Submission(long slot, long start) {}
    private volatile long latencyNs;
    private final java.util.concurrent.ArrayBlockingQueue<Submission> slots = new java.util.concurrent.ArrayBlockingQueue<>(512);
    private final Process process;
    private final Thread writer, reader, errors;
    private final Processes.Tail tail = new Processes.Tail();
    private final AtomicReference<Throwable> failure = new AtomicReference<>();
    private volatile boolean closing;
    private volatile Take take;
    public void record(Take next) { take=next; }
    private volatile long origin, submitted, held;
    private final WriteWatchdog watchdog = new WriteWatchdog();

    public VideoSession(Settings cfg, Tools tools, String codec) throws IOException {
        this(cfg, tools, codec, false);
    }

    public VideoSession(Settings cfg, Tools tools, String codec, boolean window) throws IOException {
        this.cfg = cfg;
        this.codec = codec;
        this.tools = tools;
        ready = new CountDownLatch(Tools.primes(codec) ? 2 : 0);
        // Window capture converts before crossing either process pipe. GL reads packed BGRA.
        inputFormat = window ? (codec.equals("libx264") ? "yuv420p" : "nv12") : "bgra";
        frames = new FrameQueue(window ? cfg.width()*cfg.height()*3/2 : cfg.frameBytes());
        ring = new ReplayRing(cfg.fps, cfg.clipDurationSeconds, cfg.videoBudget());
        process = new ProcessBuilder(tools.command(cfg, codec, false, inputFormat)).start();
        errors = Processes.drain(process.getErrorStream(), tail);
        reader = Thread.ofPlatform().daemon().name("VClip H.264").start(() -> {
            try (InputStream in = process.getInputStream()) {
                new AccessUnits((data, key) -> {
                    var stamp = slots.remove();
                    if (stamp.slot() < 0) {
                        if (!key) throw new IllegalStateException("Encoder did not produce independent startup pictures");
                        if (stamp.slot() == -PRIMER_FRAMES) ready.countDown();
                        return;
                    }
                    if (stamp.slot() == 0 && Tools.primes(codec) && !key)
                        throw new IllegalStateException("Missing IDR at the gameplay boundary");
                    latencyNs += System.nanoTime()-stamp.start();
                    ring.append(data, key, stamp.slot());
                    Take target=take;
                    if(target!=null)target.offer(new ReplayRing.Unit(stamp.slot(),key,data));
                }).read(in);
                if (!closing) failure.compareAndSet(null, new IOException("Encoder stopped"));
            } catch (Exception | OutOfMemoryError e) { if (!closing) failure.compareAndSet(null,e); }
        });
        writer = Thread.ofPlatform().daemon().name("VClip frames").start(this::feed);
        try {
            long start = System.nanoTime();
            while (!ready.await(50,TimeUnit.MILLISECONDS)) {
                String problem = error();
                if (problem != null) throw new IOException(problem);
                if (System.nanoTime()-start > TimeUnit.SECONDS.toNanos(10))
                    throw new IOException("No keyframe during " + codec + " startup");
            }
        } catch (InterruptedException e) {
            close();
            Thread.currentThread().interrupt();
            throw new InterruptedIOException("Encoder startup cancelled");
        } catch (IOException e) {
            close();
            throw e;
        }
    }

    public static long slot(long nanos, long origin, int fps) {
        return Math.round((nanos - origin) * (double)fps / 1_000_000_000);
    }

    private void feed() {
        long nextSlot=0, firstSlot=0;
        try (OutputStream pipe = process.getOutputStream()) {
            // Warm the actual pipe and device before ReplayEngine starts the clock
            // or opens any audio source. Negative slots never enter a recording.
            if (Tools.primes(codec)) {
                var blank = frames.acquire();
                try {
                    for (int i=-PRIMER_FRAMES; i<0 && !closing; i++) {
                        slots.add(new Submission(i,0));
                        send(pipe,blank);
                    }
                } finally { frames.release(blank); }
                ready.countDown();
            }
            while (!closing) {
                var frame = frames.poll();
                if (frame == null) continue;
                if (nextSlot == 0) {
                    origin = frame.nanos;
                    firstSlot = frame.slot();
                }
                // GL already chose a slot at presentation, before readback or
                // queue eviction. Pipe sources only carry the arrival time.
                long target = frame.slot() < 0 ? slot(frame.nanos, origin, cfg.fps) : frame.slot() - firstSlot;
                if (target < nextSlot) {
                    frames.dropped.increment();
                    frames.release(frame);
                    continue;
                }
                held += target-nextSlot;
                // Let the player hold the previous picture for missed slots.
                // Re-encoding those pixels here would starve incoming frames.
                try {
                    slots.add(new Submission(target, System.nanoTime()));
                    send(pipe, frame);
                    submitted++;
                } finally { frames.release(frame); }
                nextSlot = target+1;
            }
        } catch (Exception | OutOfMemoryError e) { if (!closing) failure.compareAndSet(null,e); }
    }

    private void send(OutputStream pipe, FrameQueue.Frame frame) throws IOException {
        watchdog.begin(System.nanoTime());
        try {
            // Windows FileOutputStream may allocate a native scratch buffer for
            // each write. Bound it even at 4K and measure progress per chunk.
            for (int off=0;off<frame.pixels.length;off+=65536) {
                pipe.write(frame.pixels,off,Math.min(65536,frame.pixels.length-off));
                watchdog.begin(System.nanoTime());
            }
            pipe.flush();
        } finally {
            watchdog.finish();
        }
    }

    // Only a lack of progress should trip the input watchdog.
    static final class WriteWatchdog {
        private volatile long start;
        void begin(long now) { start = now; }
        void finish() { start = 0; }
        boolean stalled(long now) {
            long since = start;
            return since != 0 && now - since > TimeUnit.SECONDS.toNanos(4);
        }
    }

    /** Sum of wall times from pipe admission through access-unit assembly. */
    public long latencyNs() { return latencyNs; }
    public long submitted() { return submitted; }
    public long held() { return held; }
    public long origin() { return origin; }

    public String error() {
        Throwable cause = failure.get();
        if (cause != null || !process.isAlive())
            return (cause == null ? "Encoder exited" : cause.toString()) + " " + tail;
        if (watchdog.stalled(System.nanoTime())) {
            return "FFmpeg input stalled (" + codec + ")";
        }
        if (submitted > 2L*cfg.fps && (!ring.hasKeyframe() || submitted-ring.count()>3L*cfg.fps))
            return "No decodable IDR frames. Check bitrate and memory.";
        return null;
    }
    public ReplayRing.Snapshot snapshot() {
        return ring.snapshot(origin);
    }
    /** Let already captured PBO frames reach the encoder without including gameplay after the key press. */
    public ReplayRing.Snapshot snapshot(long requestedNs,boolean paused) throws InterruptedException {
        long base=origin;
        long end=1+(long)Math.floor((requestedNs-base)*(double)cfg.fps/1e9);
        long deadline=System.nanoTime()+400_000_000L;
        while(!paused && !closing && ring.endSlot()<end && System.nanoTime()<deadline) Thread.sleep(4);
        return ring.snapshot(base,end);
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
