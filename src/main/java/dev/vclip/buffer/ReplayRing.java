package dev.vclip.buffer;
import java.util.*;

/** Snapshots share immutable encoded access units with the live ring. */
public final class ReplayRing {
    public record Unit(long index, boolean key, byte[] bytes) {}
    public record Snapshot(List<Unit> units, int trim, int fps, long origin) {
        public int pictures() { return units.size() - trim; }
        /** Timeline length in frame intervals, including holds across capture gaps. */
        public int frames() { return Math.toIntExact(units.getLast().index()-units.get(trim).index()+1); }
        public double seconds() { return frames() / (double)fps; }
        public long startNs() { return origin + units.get(trim).index() * 1_000_000_000L / fps; }
        public long bytes() { return units.stream().mapToLong(u -> u.bytes().length).sum(); }
    }
    private final ArrayDeque<Unit> queue = new ArrayDeque<>();
    private final long capacity;
    private final int fps, limit;
    private long next, encoded, bytes;
    private long savedThrough, holdUntil;
    private int retainedFloor;

    public ReplayRing(int fps, int seconds, long capacity) {
        this.fps = fps;
        this.limit = seconds * fps;
        this.capacity = capacity;
    }

    public synchronized void append(byte[] data, boolean key) {
        append(data,key,next);
    }
    public synchronized void append(byte[] data, boolean key,long index) {
        if(index<next) throw new IllegalArgumentException("Out of order frame");
        next=index+1;
        encoded++;
        if (!key && queue.isEmpty()) return;
        queue.addLast(new Unit(index, key, data));
        bytes += data.length;
        // Keep an extra GOP for pre-roll and only evict at IDR boundaries.
        boolean pressure = bytes > capacity;
        while (bytes > capacity || queue.size() > limit + 2 * fps) {
            do { bytes -= queue.removeFirst().bytes.length; }
            while (!queue.isEmpty() && !queue.getFirst().key);
        }
        // Avoid counting the same partial GOP up and down as whole GOPs expire.
        if (pressure && queue.size() < limit) {
            retainedFloor = (int)available();
            holdUntil = next + 2L * fps;
        }
    }

    public Snapshot snapshot(long origin) {
        return snapshot(origin, Long.MAX_VALUE);
    }
    public Snapshot snapshot(long origin, long endExclusive) {
        ArrayList<Unit> newestFirst;
        int trim = 0;
        synchronized (this) {
            if (queue.isEmpty()) throw new IllegalStateException("Waiting for an encoded keyframe");
            if (endExclusive <= queue.getFirst().index)
                throw new IllegalStateException("Requested frames have expired");
            long slots = Math.max(0L, Math.min(next, endExclusive) - savedThrough);
            newestFirst = new ArrayList<>((int) Math.min(queue.size(), slots + 2L * fps));
            var cursor = queue.descendingIterator();
            long earliest = savedThrough;
            while (cursor.hasNext()) {
                Unit unit = cursor.next();
                if (unit.index >= endExclusive) continue;
                if (newestFirst.isEmpty()) {
                    earliest = Math.max(savedThrough, unit.index + 1 - limit);
                    if (unit.index < earliest)
                        throw new IllegalStateException("Waiting for new frames after the last clip");
                }
                // Decode from the preceding IDR even when the previous save ended mid-GOP.
                if (unit.index < earliest) {
                    if (newestFirst.getLast().key) break;
                    trim++;
                }
                newestFirst.add(unit);
            }
        }
        // Only this snapshot owns the list. The writer can append during reordering.
        Collections.reverse(newestFirst);
        return new Snapshot(Collections.unmodifiableList(newestFirst), trim, fps, origin);
    }
    public synchronized long bytes() { return bytes; }
    public synchronized long count() { return encoded; }
    public synchronized long endSlot() { return next; }
    public synchronized void saved(Snapshot clip) {
        savedThrough = Math.max(savedThrough,clip.units().getLast().index()+1);
    }
    public synchronized boolean hasKeyframe() { return !queue.isEmpty(); }
    private long available() { return queue.isEmpty()?0:Math.min(limit, Math.max(0L,next-Math.max(savedThrough,queue.getFirst().index))); }
    /** Distinct encoded pictures in the last second of capture time. */
    public synchronized int recentFps() {
        int n=0;
        var it=queue.descendingIterator();
        while(it.hasNext() && it.next().index>=next-fps) n++;
        return n;
    }
    public synchronized double seconds() { return available() / (double)fps; }
    public synchronized double displaySeconds() {
        long frames = available();
        if (next < holdUntil && retainedFloor > 0 && frames < limit)
            frames = Math.min(frames,retainedFloor);
        return frames / (double)fps;
    }
}
