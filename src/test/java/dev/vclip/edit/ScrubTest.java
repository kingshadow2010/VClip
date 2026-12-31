package dev.vclip.edit;

import dev.vclip.media.Pictures;
import dev.vclip.storage.Catalog;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.nio.file.Path;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static dev.vclip.edit.Cut.*;
import static org.junit.jupiter.api.Assertions.*;

class ScrubTest {
    private static final Source MISSING = new Source("absent.mp4", 1, 1, SECOND, true);

    @Test void visibilityMatchesHalfOpenVideoIntervals() {
        var cut = Cut.start(MISSING, 30);
        var video = cut.parts().getFirst();
        assertTrue(Span.visibleAt(cut, video, 0));
        assertTrue(Span.visibleAt(cut, video, SECOND - 1));
        assertFalse(Span.visibleAt(cut, video, SECOND));
        assertFalse(Span.visibleAt(cut, video.place(0, SECOND), SECOND - 1));
        assertFalse(Span.visibleAt(cut, video.place(2, 0), 0));
        var hidden = cut.track(0, new Track(false, true, false, false));
        assertFalse(Span.visibleAt(hidden, video, 0));
    }

    @Test void singleFrameLimitCountsOnlyVisibleLayers() throws IOException {
        var video = Cut.start(MISSING, 30);
        var first = video.parts().getFirst();
        var cut = new Cut(1, 30, video.tracks(), List.of(first, first.place(1, 0),
                first.place(2, 0)), List.of()).track(1, new Track(false, true, false, false));
        assertEquals(1, Span.plan(cut, 0, 30, 1, true).getFirst().frames());
        var hidden = cut.track(0, new Track(false, true, false, false));
        assertTrue(Projects.resolve(hidden, List.of(), 0, () -> false).isEmpty());
        assertThrows(IOException.class, () -> Projects.resolve(hidden, List.of()));
    }

    @Test void gapDoesNotOpenOffscreenSources() throws IOException {
        for (int count : new int[]{100, 256, 500, 1000}) {
            var parts = new ArrayList<Part>();
            int gap = count / 2;
            for (int i = 0; i <= count; i++)
                if (i != gap) parts.add(new Part(MISSING, 0, i * SECOND, 0, SECOND, Map.of()));
            var cut = new Cut(1, 30, Cut.start(MISSING, 30).tracks(), parts, List.of());
            long at = gap * SECOND;
            assertTrue(Projects.resolve(cut, List.of(), at, () -> false).isEmpty());
            assertEquals(1, Span.plan(cut, at, 30, 1, true).getFirst().frames());
            assertThrows(IOException.class, () -> Projects.resolve(cut, List.of(), at - 1, () -> false));
            assertThrows(IOException.class, () -> Projects.resolve(cut, List.of(), at + SECOND, () -> false));
            assertThrows(IOException.class, () -> Projects.resolve(cut, List.of()));
        }
    }

    @Test void visibleStillIsVerifiedAndPlaybackStillRequiresAllMedia(@TempDir Path dir) throws IOException {
        var file = Pictures.save(new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB), dir, "still", 0);
        var entry = Catalog.inspect(file);
        var still = new Source(entry.path().toString(), entry.modified(), entry.bytes(), 5 * SECOND, false);
        var cut = new Cut(1, 30, Cut.start(still, 30).tracks(),
                List.of(new Part(still, 0, 0, 0, SECOND, Map.of()),
                        new Part(MISSING, 0, SECOND, 0, SECOND, Map.of())), List.of());
        var media = List.of(entry);
        assertEquals(Map.of(still, file.toAbsolutePath()), Projects.resolve(cut, media, 0, () -> false));
        assertThrows(IOException.class, () -> Projects.resolve(cut, media));
        java.nio.file.Files.delete(file);
        assertThrows(IOException.class, () -> Projects.resolve(cut, media, 0, () -> false));
    }

    @Test void staleRequestAbortsBeforeSourceVerification() {
        var cut = Cut.start(MISSING, 30);
        for (long frame : new long[]{0, -1})
            assertThrows(InterruptedIOException.class, () -> Projects.resolve(cut, List.of(), frame, () -> true));
    }
}
