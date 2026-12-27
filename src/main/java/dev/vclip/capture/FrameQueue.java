package dev.vclip.capture;
import java.util.concurrent.*;
import java.util.concurrent.atomic.LongAdder;

/** Single producer. Three reusable slots with ownership transferred until release. */
public final class FrameQueue {
    public static final class Frame {
        public final byte[] pixels;
        public long nanos;
        private Frame(int bytes) { pixels = new byte[bytes]; }
    }
    private final ArrayBlockingQueue<Frame> free = new ArrayBlockingQueue<>(3);
    private final ArrayBlockingQueue<Frame> ready = new ArrayBlockingQueue<>(3);
    public final LongAdder dropped = new LongAdder();
    private long last = Long.MIN_VALUE;

    public FrameQueue(int bytes) { for (int i=0; i<3; i++) free.add(new Frame(bytes)); }
    /** Only for background producers. Never steal a queued frame before a blocking read. */
    Frame awaitFree() throws InterruptedException { return free.take(); }
    public Frame acquire() {
        Frame f = free.poll();
        if (f == null) {
            f = ready.poll();
            dropped.increment();
        }
        return f;
    }
    public void submit(Frame frame, long timestamp) {
        if (timestamp <= last) { release(frame); dropped.increment(); return; }
        last = frame.nanos = timestamp;
        ready.add(frame);
    }
    public void release(Frame frame) { free.add(frame); }
    public int depth() { return ready.size(); }
    public Frame poll() throws InterruptedException { return ready.poll(250, TimeUnit.MILLISECONDS); }
}
