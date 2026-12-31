package dev.vclip.capture;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.*;
import java.util.concurrent.atomic.LongAdder;

/** Single producer. Three reusable slots with ownership transferred until release. */
public final class FrameQueue {
    public static final class Frame {
        public final byte[] pixels;
        public long nanos;
        private long slot;
        public long slot() { return slot; }
        private Frame(int bytes) { pixels = new byte[bytes]; }
    }
    private final ArrayBlockingQueue<Frame> free = new ArrayBlockingQueue<>(3);
    private final ArrayBlockingQueue<Frame> ready = new ArrayBlockingQueue<>(3);
    public final LongAdder dropped = new LongAdder();
    // The GL producer can rebuild its buffers mid-session, e.g. on a dimension change.
    final FramePacer pacer = new FramePacer();
    private long last = Long.MIN_VALUE;

    public FrameQueue(int bytes) { for (int i=0; i<3; i++) free.add(new Frame(bytes)); }
    Frame awaitFree() throws InterruptedException { return free.take(); }

    /** Windows pipe reader only. The caller must submit or return the completed frame. */
    Frame readFrame(InputStream pipe) throws IOException, InterruptedException {
        Frame frame = free.poll();
        int first = -1;
        if (frame == null) {
            // A stationary desktop may not send another frame. Keep the entire backlog
            // available to the encoder until the first byte of a new picture arrives.
            first = pipe.read();
            if (first < 0) throw new EOFException("Capture stream ended");
            frame = free.poll();
            if (frame == null) {
                frame = ready.poll();
                if (frame == null) frame = awaitFree();
                else dropped.increment();
            }
        }
        boolean complete = false;
        try {
            int offset = 0;
            if (first >= 0) frame.pixels[offset++] = (byte) first;
            while (offset < frame.pixels.length) {
                int count = Math.min(65536, frame.pixels.length - offset);
                if (pipe.readNBytes(frame.pixels, offset, count) != count)
                    throw new EOFException("Incomplete capture frame");
                offset += count;
            }
            complete = true;
            return frame;
        } finally {
            if (!complete) release(frame);
        }
    }

    public Frame acquire() {
        Frame f = free.poll();
        if (f == null) {
            f = ready.poll();
            dropped.increment();
        }
        return f;
    }
    public void submit(Frame frame, long timestamp) {
        submit(frame, timestamp, -1);
    }
    void submit(Frame frame, long timestamp, long slot) {
        if (timestamp <= last) { release(frame); dropped.increment(); return; }
        frame.slot = slot;
        last = frame.nanos = timestamp;
        ready.add(frame);
    }
    public void release(Frame frame) { free.add(frame); }
    public int depth() { return ready.size(); }
    public Frame poll() throws InterruptedException { return ready.poll(250, TimeUnit.MILLISECONDS); }
}
