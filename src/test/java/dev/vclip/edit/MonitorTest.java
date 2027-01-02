package dev.vclip.edit;

import java.awt.image.BufferedImage;
import java.util.HashSet;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MonitorTest {
    @Test void slowConsumerKeepsItsPixelsWhenDecoderRunsAhead(){
        try(var monitor=new Monitor()){
            var pool=new BufferedImage[3];
            var used=new HashSet<BufferedImage>();
            Monitor.Frame shown=null;
            for(int i=1;i<=1000;i++){
                var next=monitor.nextImage(pool,16,8);
                used.add(next);
                if(monitor.frame!=null)assertNotSame(monitor.frame.image(),next);
                next.setRGB(0,0,i);
                monitor.frame=new Monitor.Frame(next,i);
                if(shown!=null)assertEquals(shown.time(),shown.image().getRGB(0,0)&0xffffff);
                if(i%7==1)shown=monitor.acquireFrame();
            }
            assertEquals(3,used.size());
            assertEquals(1000,monitor.acquireFrame().time());
        }
    }

    @Test void publicationDuringDecodeCannotExposePartialPixels(){
        try(var monitor=new Monitor()){
            var pool=new BufferedImage[3];
            var first=monitor.nextImage(pool,64,36);
            monitor.frame=new Monitor.Frame(first,0);
            var decoding=monitor.nextImage(pool,64,36);
            assertSame(first,monitor.acquireFrame().image());
            assertNotSame(first,decoding);
            monitor.frame=new Monitor.Frame(decoding,1);
            var pending=monitor.nextImage(pool,64,36);
            assertNotSame(first,pending);
            assertNotSame(decoding,pending);
            assertSame(decoding,monitor.acquireFrame().image());
            assertSame(first,monitor.nextImage(pool,64,36));
        }
    }
}
