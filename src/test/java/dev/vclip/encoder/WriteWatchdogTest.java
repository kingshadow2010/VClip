package dev.vclip.encoder;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class WriteWatchdogTest {
    @Test void catchUpMeasuresEachWriteAndStillDetectsBlockedInput() {
        var watchdog = new VideoSession.WriteWatchdog();
        long now = 1;
        for (int i=0; i<120; i++) {
            watchdog.begin(now);
            now += 50_000_000L;
            assertFalse(watchdog.stalled(now));
            watchdog.finish();
        }
        assertFalse(watchdog.stalled(now+8_000_000_000L));
        watchdog.begin(now);
        assertTrue(watchdog.stalled(now+4_000_000_001L));
        watchdog.finish();
        assertFalse(watchdog.stalled(now+5_000_000_000L));
    }
}
