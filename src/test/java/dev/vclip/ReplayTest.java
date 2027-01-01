package dev.vclip;

import dev.vclip.buffer.ReplayRing;
import dev.vclip.capture.FrameQueue;
import dev.vclip.config.*;
import dev.vclip.encoder.*;
import dev.vclip.storage.*;
import java.nio.file.*;
import java.time.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class ReplayTest {
    @TempDir Path root;
    @Test void highRateSettings() throws Exception {
        var config = new ConfigStore(root, root);
        var s = new Settings();
        s.fps = 120;
        s.validate();
        ConfigStore.write(config.file, s);
        assertEquals(120, config.load().fps);
        s.resolution = "1080p";
        assertThrows(IllegalArgumentException.class, s::validate);
        s.resolution = "custom";
        s.customWidth = 1282;
        assertThrows(IllegalArgumentException.class, s::validate);
    }
    @Test void migrationAndPersistence() throws Exception {
        var config = new ConfigStore(root,root);
        Path old = Files.createDirectories(root.resolve("config/clipx")).resolve("config.json");
        String json = """
            {"clipDurationSeconds":45,"audioEnabled":true,"fps":120,"quality":"HIGH","audioMode":"game_and_mic"}
            """;
        Files.writeString(old,json);
        Settings settings = config.load();
        assertEquals(45,settings.clipDurationSeconds);
        assertEquals("high",settings.quality);
        assertEquals("off",settings.audioMode);
        assertEquals(60,settings.fps);
        assertEquals(json,Files.readString(old));
        settings.customWidth = 419;
        assertThrows(IllegalArgumentException.class,settings::validate);
        settings.customWidth = 420;
        settings.quality = "custom";
        settings.bitrateMbps = 5.25;
        ConfigStore.write(config.file,settings);
        assertEquals(5250,config.load().kbps());
        Files.writeString(config.file,"{bad");
        assertThrows(Exception.class,config::load);
        assertEquals("{bad",Files.readString(config.file));
    }
    @Test void memoryLimitedCounterDoesNotBounce() {
        var ring = new ReplayRing(60,60,48*60+20);
        for(int i=0;i<60*55;i++){
            ring.append(new byte[1],i%60==0);
            if(i>=48*60+20) {
                assertEquals(47,(int)ring.displaySeconds());
                assertTrue(ring.displaySeconds()<=ring.seconds());
            }
        }
    }
    @Test void resetPreservesInFlightFramesAndPreroll() {
        var ring = new ReplayRing(30,60,5000);
        for(int i=0;i<100;i++) ring.append(new byte[1],i%30==0);
        var clip=ring.snapshot(0);
        for(int i=100;i<115;i++) ring.append(new byte[1],false);
        assertEquals(115,ring.snapshot(0).frames());
        ring.saved(clip);
        assertEquals(.5,ring.displaySeconds());
        var second=ring.snapshot(0);
        assertEquals(15,second.frames());
        assertEquals(10,second.trim());
        assertEquals(100,second.units().get(second.trim()).index());
        ring.saved(second);
        assertEquals(0,ring.seconds());
        assertTrue(ring.hasKeyframe());
        assertThrows(IllegalStateException.class,()->ring.snapshot(0));
    }
    @Test void ringAndTime() {
        var ring = new ReplayRing(30,5,1000);
        for(int i=0;i<207;i++) ring.append(new byte[5],i%30==0);
        var snapshot = ring.snapshot(200);
        assertEquals(5,snapshot.seconds());
        assertEquals(27,snapshot.trim());
        assertEquals(1900000200L,snapshot.startNs());
        assertTrue(snapshot.units().getFirst().key());
        for(int i=207;i<500;i++) ring.append(new byte[25],i%30==0);
        assertTrue(ring.bytes()<=1000);
        assertEquals(206,snapshot.units().getLast().index());
        assertEquals(7,VideoSession.slot(234000000,0,30));
    }
    @Test void handoff() throws Exception {
        var queue = new FrameQueue(4);
        var future = CompletableFuture.runAsync(()->{
            for(int i=1;i<=10000;i++){
                var f = queue.acquire();
                if(f!=null){ f.pixels[0]=(byte)i; queue.submit(f,i); }
            }
        });
        long prev = 0;
        FrameQueue.Frame frame;
        while((frame=queue.poll())!=null) {
            assertTrue(frame.nanos>prev);
            assertEquals((byte)frame.nanos,frame.pixels[0]);
            prev=frame.nanos;
            queue.release(frame);
        }
        future.get();
        assertTrue(prev>0);
        assertTrue(queue.dropped.sum()>0 || prev==10000);
    }
    @Test void receiptDistinguishesRecordingAndRejectsChanges() throws Exception {
        Settings cfg=new Settings();
        var take=Storage.publish(Files.writeString(root.resolve("tmp"),"one"),cfg,root,LocalDateTime.now(),Storage.Origin.MANUAL);
        assertEquals(Storage.Origin.MANUAL,take.origin());
        assertTrue(take.owned());
        Path receipt=root.resolve("."+take.name()+".vclip");
        String legacy=Files.readString(receipt).substring("manual\n".length());
        Files.writeString(receipt,legacy);
        assertEquals(Storage.Origin.LEGACY,take.origin());
        assertTrue(take.owned());
        Files.writeString(receipt,"other\n"+legacy);
        assertFalse(take.owned());
        Files.writeString(receipt,"manual\n"+legacy);
        Files.writeString(take.path(),"changed");
        assertFalse(Storage.inspect(take.path()).owned());
    }
    @Test void collisionsAndRetention() throws Exception {
        Settings cfg = new Settings();
        cfg.filename="clip";
        Path existing=Files.writeString(root.resolve("clip.mp4"),"original");
        var a=Storage.publish(Files.writeString(root.resolve("tmp"),"one"),cfg,root,LocalDateTime.now());
        assertEquals("clip (1).mp4",a.name());
        assertEquals(Storage.Origin.REPLAY,a.origin());
        cfg.maxStorageBytes=11;
        Path tmp=Files.writeString(root.resolve("tmp"),"two");
        assertThrows(java.io.IOException.class,()->Storage.publish(tmp,cfg,root,LocalDateTime.now()));
        assertTrue(Files.exists(a.path()));
        cfg.cleanup=true;
        var b=Storage.publish(tmp,cfg,root,LocalDateTime.now());
        assertTrue(Files.exists(b.path()));
        assertFalse(Files.exists(a.path()));
        assertEquals("original",Files.readString(existing));
        Files.writeString(b.path(),"changed");
        assertThrows(java.io.IOException.class,()->Storage.delete(root,b));
    }

    @Test void warmupDoesNotEnterReplayOrShiftItsClock() throws Exception {
        String exe=System.getenv("VCLIP_TEST_FFMPEG");
        Assumptions.assumeTrue(exe!=null);
        var cfg=new Settings();
        cfg.ffmpeg=exe;
        cfg.fps=60;
        var tools=Tools.find(cfg,root);
        var codecs=new java.util.LinkedHashSet<>(java.util.List.of("libx264",tools.select(cfg,false,System.out::println)));
        for(String codec:codecs){
            if(!codec.equals("libx264")&&!codec.equals("h264_qsv"))continue;
            try(var video=new VideoSession(cfg,tools,codec)){
                assertEquals(0,video.ring.count());
                assertEquals(0,video.submitted());
                assertEquals(0,video.held());
                assertEquals(0,video.latencyNs());
                assertEquals(0,video.origin());
                long start=System.nanoTime();
                for(int i=0;i<6;i++){
                    var frame=video.frames.acquire();
                    assertNotNull(frame);
                    java.util.Arrays.fill(frame.pixels,(byte)(i==0?255:20));
                    video.frames.submit(frame,start+Math.round(i*1e9/cfg.fps));
                    while(video.submitted()<=i){
                        assertNull(video.error());
                        assertTrue(System.nanoTime()-start<10_000_000_000L);
                        Thread.sleep(1);
                    }
                }
                while(video.ring.count()<2){
                    assertNull(video.error());
                    assertTrue(System.nanoTime()-start<10_000_000_000L);
                    Thread.sleep(1);
                }
                var snapshot=video.snapshot();
                assertEquals(start,snapshot.startNs());
                assertEquals(0,video.frames.dropped.sum());
                assertEquals(6,video.submitted());
                assertTrue(snapshot.pictures()<=6);
                var first=snapshot.units().getFirst();
                assertTrue(first.key());
                assertEquals(0,first.index());
                Path h264=root.resolve(codec+".h264"),raw=root.resolve(codec+".yuv");
                Files.write(h264,first.bytes());
                Processes.run(java.util.List.of(exe,"-v","error","-i",h264.toString(),"-frames:v","1",
                        "-pix_fmt","yuv420p","-f","rawvideo",raw.toString()),10);
                try(var pixels=Files.newInputStream(raw)){
                    assertTrue(pixels.read()>210,"First visible frame must be the white gameplay input");
                }
            }
        }
    }

    @Test void video() throws Exception {
        String ff=System.getenv("VCLIP_TEST_FFMPEG");
        Assumptions.assumeTrue(ff!=null,"Set VCLIP_TEST_FFMPEG to run real codecs");
        Settings cfg=new Settings();
        cfg.clipDurationSeconds=5;
        cfg.ffmpeg=ff;
        Tools tools=Tools.find(cfg,root);
        for (int fps : new int[]{30,60,120}) {
            cfg.fps=fps;
            String codec=tools.select(cfg,fps==30,System.out::println);
            Path folder=root.resolve("video"+fps);
            long start=System.nanoTime();
            try (var session=new VideoSession(cfg,tools,codec)) {
                for(int i=0;i<fps*6+24;i++){
                    while(session.submitted()<i){
                        if(session.error()!=null) fail(session.error());
                        if(System.nanoTime()-start>60_000_000_000L) fail("timeout");
                        Thread.sleep(1);
                    }
                    var f=session.frames.acquire();
                    assertNotNull(f);
                    java.util.Arrays.fill(f.pixels,(byte)(i%255));
                    session.frames.submit(f,start+Math.round(i*1e9/fps));
                }
                // Cross the exact GOP boundary so the clip exercises pre-roll trimming even with encoder latency.
                for(int i=0;i<100 && session.ring.count()<=fps*6;i++) Thread.sleep(20);
                System.out.printf("720p%d %s: %d submitted / %d parsed in %.2fs, %d bytes, error=%s%n",
                    fps,codec,session.submitted(),session.ring.count(),(System.nanoTime()-start)/1e9,session.ring.bytes(),session.error());
                var snapshot=session.snapshot();
                assertEquals(5,snapshot.seconds());
                assertTrue(snapshot.trim()>0);
                assertThrows(java.io.IOException.class,()->Muxer.save(tools,cfg,folder,snapshot,new byte[0],new AtomicBoolean(true)));
                assertEquals(0,Storage.scan(folder).size());
                long before=System.nanoTime();
                var result=Muxer.save(tools,cfg,folder,snapshot,fps>=60 ? new byte[480000] : new byte[0],new AtomicBoolean());
                System.out.printf("Verified and finalized in %.3fs%n",(System.nanoTime()-before)/1e9);
                String visible=Processes.run(java.util.List.of(tools.ffprobe(),"-v","error","-select_streams","v:0",
                        "-count_frames","-show_entries","stream=nb_read_frames","-of","csv=p=0",result.path().toString()),30);
                assertEquals(""+fps*5,visible);
                Processes.run(java.util.List.of(tools.ffmpeg(),"-nostdin","-v","error","-xerror","-i",result.path().toString(),"-f","null","-"),30);
            }
        }
    }
}
