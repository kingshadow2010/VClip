package dev.vclip.capture;

/** Assign a unique presentation slot before requesting a GPU readback. */
final class FramePacer {
    private static final long SECOND = 1_000_000_000L;
    private long origin, next, due;

    /** Returns -1 for a presentation that would repeat an occupied slot. */
    long select(long time, int fps) {
        if (next == 0) origin = time;
        long elapsed = time - origin;
        if (elapsed < due) return -1;
        long ticks = elapsed * fps;
        long slot = (ticks + SECOND / 2) / SECOND;
        // A small render hitch can put two consecutive pictures just inside the
        // same rounding bucket. Allow the first to fill the preceding vacant slot
        // by at most 4 ms beyond its midpoint. Never carry delay into the clock.
        long grace = Math.min(SECOND / 4, 4_000_000L * fps);
        if (slot == next + 1 && ticks - next * SECOND <= SECOND / 2 + grace)
            slot = next;
        next = slot + 1;
        long boundary = next * SECOND - SECOND / 2;
        // Do not immediately read back another picture after a late submission.
        due = (Math.max(boundary, ticks + SECOND / 4) + fps - 1) / fps;
        return slot;
    }
}
