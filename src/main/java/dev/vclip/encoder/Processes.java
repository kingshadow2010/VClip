package dev.vclip.encoder;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

public final class Processes {
    private Processes() {}
    public static final class Tail extends OutputStream {
        private final byte[] buffer = new byte[4096];
        private long pos;
        public synchronized void write(int b) { buffer[(int)(pos++ % buffer.length)] = (byte)b; }
        public synchronized String toString() {
            int len = (int)Math.min(buffer.length, pos);
            byte[] tail = new byte[len];
            for (int i = 0; i < len; i++) tail[i] = buffer[(int)((pos - len + i) % buffer.length)];
            return new String(tail, StandardCharsets.UTF_8).trim();
        }
    }
    public static Thread drain(InputStream in, OutputStream out) {
        return Thread.ofPlatform().daemon().name("VClip process output").start(() -> {
            try (in) { in.transferTo(out); }
            catch (IOException e) {
                System.getLogger("VClip").log(System.Logger.Level.DEBUG,"Pipe ended",e);
            }
        });
    }
    public static String run(List<String> args, int seconds) throws IOException, InterruptedException {
        return run(args, seconds, new AtomicBoolean());
    }
    public static String run(List<String> args, int seconds, AtomicBoolean cancel) throws IOException, InterruptedException {
        Process child = new ProcessBuilder(args).redirectErrorStream(true).start();
        Tail text = new Tail();
        Thread reader = drain(child.getInputStream(), text);
        try {
            child.getOutputStream().close();
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds);
            while (!child.waitFor(100, TimeUnit.MILLISECONDS)) {
                if (cancel.get()) throw new IOException("Save cancelled");
                if (System.nanoTime() > deadline) throw new IOException("Timed out: " + args.getFirst());
            }
            reader.join(1500);
            if (child.exitValue() != 0) throw new IOException(args.getFirst() + " exited " + child.exitValue() + ": " + text);
            return text.toString();
        } finally {
            if (child.isAlive()) {
                child.toHandle().destroyForcibly();
                if(!child.waitFor(2,TimeUnit.SECONDS))
                    System.getLogger("VClip").log(System.Logger.Level.WARNING,"Media process still exiting");
            }
        }
    }
}
