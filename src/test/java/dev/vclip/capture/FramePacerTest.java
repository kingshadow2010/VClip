package dev.vclip.capture;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class FramePacerTest {
    @Test void shortHitchDoesNotDiscardTheFollowingOnTimePicture() {
        var clock = new FramePacer();
        assertEquals(0, clock.select(0, 60));
        // 26 and 34 ms both round to slot 2. Both represent distinct presentations.
        assertEquals(1, clock.select(26_000_000, 60));
        assertEquals(-1, clock.select(26_000_001, 60));
        assertEquals(2, clock.select(34_000_000, 60));
        assertEquals(3, clock.select(50_000_000, 60));
        assertEquals(60, clock.select(1_000_000_000, 60));
        assertEquals(-1, clock.select(999_999_999, 60));
    }

    @Test void pacingStaysOnTheOriginalClockAcrossLongSessions() {
        for (int fps : new int[]{24, 30, 48, 60, 120}) {
            var clock = new FramePacer();
            long start = -10_000_000_000L;
            long last = -1;
            for (int i = 0; i < 117 * 60; i++) {
                long t = i * 1_000_000_000L / 117;
                long slot = clock.select(start + t, fps);
                if (slot == -1) continue;
                assertTrue(slot > last);
                assertTrue(Math.abs(t - slot * 1_000_000_000L / fps) <= 500_000_000L / fps + 4_000_001L);
                if (fps < 117) assertEquals(last + 1, slot);
                last = slot;
            }
            assertEquals(86400L * fps, clock.select(start + 86_400_000_000_000L, fps));
        }
    }

    @Test void evictionKeepsTheOriginalPresentationAndPipeFramesClearIt() throws Exception {
        var queue = new FrameQueue(1);
        for (int i = 0; i < 4; i++) queue.submit(queue.acquire(), 10 + i, i + 5);
        assertEquals(1, queue.dropped.sum());
        for (int i = 1; i < 4; i++) {
            var frame = queue.poll();
            assertEquals(i + 5, frame.slot());
            assertEquals(i + 10, frame.nanos);
            queue.release(frame);
        }
        queue.submit(queue.acquire(), 15);
        assertEquals(-1, queue.poll().slot());
    }
}
