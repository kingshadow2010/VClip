package dev.vclip.gui;

import java.util.ArrayDeque;
import java.util.concurrent.CompletionException;
import java.util.concurrent.RejectedExecutionException;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class HomeRefreshTest {
    @Test void hitMapIsExclusiveUntilPixelsArrive() {
        var work = new ArrayDeque<Runnable>();
        var home = new HomeRefresh(work::add);
        var events = new StringBuilder();
        home.start(() -> { events.append("paint"); return new int[]{8}; });
        assertFalse(home.allowed());
        assertThrows(IllegalStateException.class, home::take);
        assertThrows(IllegalStateException.class, home::deliver);
        assertTrue(home.defer(() -> events.append(" click")));
        assertTrue(home.defer(() -> events.append(" release")));
        work.remove().run();
        assertEquals("paint", events.toString());
        assertTrue(home.busy());
        assertArrayEquals(new int[]{8}, home.take());
        home.deliver();
        assertEquals("paint click release", events.toString());
        assertFalse(home.allowed());
        assertFalse(home.defer(() -> fail("interactive screen")));
    }

    @Test void closeAndFailureCannotReplayClicks() {
        var work = new ArrayDeque<Runnable>();
        var home = new HomeRefresh(work::add);
        home.start(() -> { fail("retired work"); return null; });
        home.defer(() -> fail("closed"));
        home.close();
        work.remove().run();
        home.deliver();
        var failed = new HomeRefresh(r -> { throw new RejectedExecutionException(); });
        failed.start(() -> null);
        failed.defer(() -> fail("partial hit targets"));
        assertThrows(CompletionException.class, failed::take);
        failed.deliver();
        assertFalse(failed.allowed());
        assertFalse(failed.busy());
    }
}
