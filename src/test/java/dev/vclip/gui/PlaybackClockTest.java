package dev.vclip.gui;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PlaybackClockTest {
    @Test void exportStatusChangesReuseTheStripAndSkipUnchangedUploads(){
        for(int width:new int[]{960,1280,1366,1920,2560}){
            int pixels=width-416;
            var strip=new StatusStrip(pixels,pixels,StatusStrip.HEIGHT);
            int[] first=strip.update("15%   Encoding",false);
            int[] original=first.clone();
            assertEquals(pixels*StatusStrip.HEIGHT,first.length);
            assertNull(strip.update("15%   Encoding",false));
            assertSame(first,strip.update("16%   Encoding",false));
            assertFalse(java.util.Arrays.equals(original,first));
            assertSame(first,strip.update("16%   Encoding",true));
            for(int color:first)assertEquals(255,color>>>24);
        }
    }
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
