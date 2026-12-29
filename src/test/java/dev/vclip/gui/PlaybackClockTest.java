package dev.vclip.gui;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PlaybackClockTest {
    @Test void updateOnlyOnChangedTimeOrDurationAtEachScale(){
        for(int[] screen:new int[][]{{960,600},{1280,720},{1366,768},{1920,1080},{2560,1440}}){
            double scale=Surface.scale(screen[0],screen[1]);
            int logical=(int)Math.round(screen[0]/scale);
            int width=PlaybackClock.width(logical);
            assertTrue(PlaybackClock.X+width<=logical-257);
            int w=(int)Math.round(width*scale),h=(int)Math.round(PlaybackClock.HEIGHT*scale);
            var clock=new PlaybackClock(width,w,h);
            int[] first=clock.update(0,30_000_000);
            assertEquals(w*h,first.length);
            int[] original=first.clone();
            assertNull(clock.update(0,30_000_000));
            assertSame(first,clock.update(825_000,30_000_000));
            assertFalse(java.util.Arrays.equals(original,first));
            assertNotNull(clock.update(825_000,45_000_000));
            for(int color:first)assertEquals(255,color>>>24);
        }
    }
}
