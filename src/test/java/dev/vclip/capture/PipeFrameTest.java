package dev.vclip.capture;

import java.io.*;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import static org.junit.jupiter.api.Assertions.*;

@Timeout(5)
class PipeFrameTest {
    private static FrameQueue full(int size) {
        var queue = new FrameQueue(size);
        for (int i = 1; i <= 3; i++) queue.submit(queue.acquire(), i);
        return queue;
    }

    @Test void idleOrClosedPipeKeepsEveryQueuedFrame() throws Exception {
        var queue = full(4);
        assertThrows(EOFException.class, () -> queue.readFrame(InputStream.nullInputStream()));
        assertEquals(3, queue.depth());
        assertEquals(0, queue.dropped.sum());
        assertEquals(1, queue.poll().nanos);
    }

    @Test void newPictureReplacesOnlyOldestReadySlot() throws Exception {
        var queue = full(65539);
        var bytes = new byte[65539];
        Arrays.fill(bytes, (byte) 42);
        bytes[0] = (byte) 255;
        bytes[bytes.length - 1] = 17;
        var frame = queue.readFrame(new ByteArrayInputStream(bytes));
        assertArrayEquals(bytes, frame.pixels);
        queue.submit(frame, 4);
        assertEquals(1, queue.dropped.sum());
        for (int i = 2; i <= 4; i++) assertEquals(i, queue.poll().nanos);
    }

    @Test void usesSlotReturnedWhileWaitingForPixels() throws Exception {
        var queue = full(2);
        var encoding = queue.poll();
        var input = new ByteArrayInputStream(new byte[]{0, 7}) {
            @Override public int read() {
                assertEquals(2, queue.depth());
                queue.release(encoding);
                return super.read();
            }
        };
        var frame = queue.readFrame(input);
        assertSame(encoding, frame);
        assertArrayEquals(new byte[]{0, 7}, frame.pixels);
        assertEquals(2, queue.depth());
        assertEquals(0, queue.dropped.sum());
    }

    @Test void truncatedInputReturnsSlotAndNeverPublishesPartialPixels() throws Exception {
        var queue = new FrameQueue(4);
        for (int i = 0; i < 6; i++)
            assertThrows(EOFException.class, () -> queue.readFrame(new ByteArrayInputStream(new byte[3])));
        assertEquals(0, queue.depth());
        for (int i = 0; i < 3; i++) assertNotNull(queue.acquire());
        assertEquals(0, queue.dropped.sum());
    }

    @Test void neverReusesFrameOwnedByEncoder() throws Exception {
        var queue = full(3);
        var encoding = queue.poll();
        encoding.pixels[0] = 90;
        assertThrows(EOFException.class, () -> queue.readFrame(new ByteArrayInputStream(new byte[]{9})));
        assertEquals(90, encoding.pixels[0]);
        assertEquals(1, queue.dropped.sum());
        assertEquals(3, queue.poll().nanos);
        assertNotSame(encoding, queue.awaitFree());
    }
}
