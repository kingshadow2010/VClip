package dev.vclip.buffer;

import java.util.List;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import static org.junit.jupiter.api.Assertions.*;

@Timeout(10)
class ReplaySnapshotTest {
    private static List<Long> indices(ReplayRing.Snapshot clip) {
        return clip.units().stream().map(ReplayRing.Unit::index).toList();
    }

    @Test void preRollCrossesTheSaveBoundaryButDoesNotExtendAudio() {
        var ring = new ReplayRing(10, 1, 100);
        for (long slot : new long[]{0, 2, 4, 9, 11, 15, 20, 21})
            ring.append(new byte[1], slot == 0 || slot == 15 || slot == 21, slot);
        var first = ring.snapshot(50, 11);
        assertEquals(List.of(0L, 2L, 4L, 9L), indices(first));
        ring.saved(first);
        assertThrows(IllegalStateException.class, () -> ring.snapshot(50, 11));
        var next = ring.snapshot(50, 20);
        assertEquals(List.of(0L, 2L, 4L, 9L, 11L, 15L), indices(next));
        assertEquals(4, next.trim());
        assertEquals(5, next.frames());
        assertEquals(2, next.pictures());
        assertEquals(1_100_000_050L, next.startNs());
        assertEquals(List.of(15L, 20L, 21L), indices(ring.snapshot(50)));
        assertEquals(0, ring.snapshot(50).trim());
    }

    @Test void sparseBoundaryIncludesTheMostRecentOlderKey() {
        var ring = new ReplayRing(5, 1, 100);
        for (long i : new long[]{0, 1, 3, 6, 10, 11, 13})
            ring.append(new byte[1], i == 0 || i == 3 || i == 13, i);
        var clip = ring.snapshot(0, 13);
        assertEquals(List.of(3L, 6L, 10L, 11L), indices(clip));
        assertEquals(2, clip.trim());
        assertEquals(2, clip.frames());
    }

    @Test void evictionPreservesOutstandingSnapshotsAndReportsExpiredRequests() {
        var ring = new ReplayRing(30, 30, 3);
        assertThrows(IllegalStateException.class, () -> ring.snapshot(0));
        byte[] key = {5};
        ring.append(key, true);
        ring.append(new byte[1], false);
        var original = ring.snapshot(0);
        ring.append(new byte[1], true);
        ring.append(new byte[1], false);
        assertThrows(IllegalStateException.class, () -> ring.snapshot(0, 2));
        assertEquals(List.of(2L, 3L), indices(ring.snapshot(0)));
        assertEquals(List.of(0L, 1L), indices(original));
        assertSame(key, original.units().getFirst().bytes());
        assertThrows(UnsupportedOperationException.class, () -> original.units().clear());
    }

    @Test void readersKeepConsistentSnapshotsDuringContinuousWrites() throws Exception {
        var ring = new ReplayRing(60, 1, 256);
        ring.append(new byte[1], true);
        try (var workers = Executors.newFixedThreadPool(2)) {
            var gate = new java.util.concurrent.CyclicBarrier(2);
            var writer = workers.submit(() -> {
                gate.await();
                for (int i = 1; i <= 20_000; i++) ring.append(new byte[1], i % 30 == 0, i);
                return ring.count();
            });
            var reader = workers.submit(() -> {
                gate.await();
                for (int i = 0; i < 1000; i++) {
                    var clip = ring.snapshot(0);
                    assertTrue(clip.units().getFirst().key());
                    assertTrue(clip.frames() > 0 && clip.frames() <= 60);
                    assertTrue(clip.trim() < 30);
                    assertEquals(clip.units().size(), clip.trim() + clip.frames());
                }
                return true;
            });
            assertTrue(reader.get());
            assertEquals(20_001L, writer.get().longValue());
        }
    }

    @Test void boundedReadsAgreeWithForwardSelectionAcrossSparseRecordings() {
        var random = new java.util.Random(71_203);
        for (int trial = 0; trial < 2000; trial++) {
            var ring = new ReplayRing(10, 1, 100);
            var all = new java.util.ArrayList<ReplayRing.Unit>();
            int count = 1 + random.nextInt(30); // Fits without eviction, including pre-roll.
            long slot = 0;
            for (int i = 0; i < count; i++) {
                slot += 1 + random.nextInt(5);
                boolean key = i == 0 || random.nextInt(5) == 0;
                byte[] bytes = {(byte) i};
                all.add(new ReplayRing.Unit(slot, key, bytes));
                ring.append(bytes, key, slot);
            }
            long savedThrough = 0;
            if (random.nextBoolean()) {
                savedThrough = all.get(random.nextInt(count)).index() + 1;
                ring.saved(ring.snapshot(0, savedThrough));
            }
            long cutoff = random.nextInt((int) slot + 4);
            int end = 0;
            while (end < count && all.get(end).index() < cutoff) end++;
            if (end == 0 || all.get(end - 1).index() < savedThrough) {
                assertThrows(IllegalStateException.class, () -> ring.snapshot(0, cutoff));
                continue;
            }
            long earliest = Math.max(savedThrough, all.get(end - 1).index() + 1 - 10);
            int first = 0;
            while (all.get(first).index() < earliest) first++;
            int key = first;
            while (!all.get(key).key()) key--;
            var actual = ring.snapshot(0, cutoff);
            assertEquals(all.subList(key, end), actual.units(), "trial " + trial);
            assertEquals(first - key, actual.trim(), "trim " + trial);
        }
    }
}
