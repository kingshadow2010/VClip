package dev.vclip;

import com.sun.jna.Native;
import com.sun.jna.Pointer;
import dev.vclip.capture.Timeline;
import dev.vclip.capture.WindowCapture;
import dev.vclip.config.Settings;
import dev.vclip.encoder.*;
import java.awt.*;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.swing.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

/** Opt in on a Windows desktop. Monitor capture requires an additional explicit opt-in. */
@EnabledIfEnvironmentVariable(named="VCLIP_TEST_WINDOW", matches="1")
class WindowCaptureTest {
    /** Private local check. No frame contents leave RAM or enter the test report. */
    @Test @EnabledIfEnvironmentVariable(named="VCLIP_TEST_DISPLAY", matches="1")
    void displayToReplay(@TempDir Path root) throws Exception {
        var cfg=new Settings();
        cfg.desktopCapture=true;
        cfg.resolution="480p";
        cfg.clipDurationSeconds=3;
        cfg.ffmpeg=System.getenv("VCLIP_TEST_FFMPEG");
        var tools=Tools.find(cfg,root);
        var clock=new Timeline();
        // Exercise display changes even when there is no mouse or keyboard activity.
        JFrame target=new JFrame("VClip display test");
        Timer animation=new Timer(32,e->target.getContentPane().setBackground(
                Color.getHSBColor((System.nanoTime()%1000000000L)/1e9f,1,1)));
        SwingUtilities.invokeAndWait(()->{
            target.setSize(230,130);
            target.setLocationRelativeTo(null);
            target.setVisible(true);
            animation.start();
        });
        try(var video=new VideoSession(cfg,tools,"libx264",true);
            var source=new WindowCapture(0,video,clock)){
            long end=System.nanoTime()+15_000_000_000L;
            while(video.ring.count()<30 && System.nanoTime()<end){
                assertNull(source.error());
                assertNull(video.error());
                Thread.sleep(50);
            }
            assertTrue(source.hasFrame());
            assertTrue(video.ring.count()>=30);
            assertTrue(video.snapshot().frames()>0);
        } finally {
            SwingUtilities.invokeAndWait(()->{animation.stop();target.dispose();});
        }
    }

    @Test void captureAndFinalize(@TempDir Path root) throws Exception {
        JFrame frame = new JFrame("VClip capture test");
        Timer timer = new Timer(16, e -> frame.getContentPane().setBackground(
                Color.getHSBColor((System.nanoTime()%1000000000L)/1e9f,1,1)));
        try {
            SwingUtilities.invokeAndWait(() -> {
                frame.setSize(640,360);
                frame.setVisible(true);
                timer.start();
            });
            long handle = Pointer.nativeValue(Native.getWindowPointer(frame));
            var s = new Settings();
            s.resolution="480p";
            s.fps=120;
            s.clipDurationSeconds=2;
            s.ffmpeg=System.getenv("VCLIP_TEST_FFMPEG");
            var tools=Tools.find(s,root);
            try (var video=new VideoSession(s,tools,tools.select(s,false,System.out::println),true);
                 var source=new WindowCapture(handle,video,new Timeline())) {
                long deadline=System.nanoTime()+45_000_000_000L;
                while(video.ring.count()<360 && System.nanoTime()<deadline) {
                    assertNull(source.error());
                    assertNull(video.error());
                    Thread.sleep(50);
                }
                assertTrue(video.ring.count()>=360, "Received "+video.ring.count()+" frames from the animated window");
                var clip=video.snapshot();
                assertTrue(clip.frames()<=240 && clip.seconds()>1.8);
                var result=Muxer.save(tools,s,root,clip,new byte[0],new AtomicBoolean());
                String count=Processes.run(java.util.List.of(tools.ffprobe(),"-v","error","-count_frames",
                        "-show_entries","stream=nb_read_frames","-of","csv=p=0",result.path().toString()),20);
                assertEquals(""+(clip.units().size()-clip.trim()),count);
            }
        } finally {
            SwingUtilities.invokeAndWait(() -> { timer.stop(); frame.dispose(); });
        }
    }
}
