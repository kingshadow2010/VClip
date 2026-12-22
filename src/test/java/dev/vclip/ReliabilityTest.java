package dev.vclip;

import dev.vclip.audio.PcmRing;
import dev.vclip.buffer.ReplayRing;
import dev.vclip.capture.*;
import dev.vclip.config.*;
import dev.vclip.encoder.*;
import dev.vclip.storage.*;
import java.nio.file.*;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class ReliabilityTest {
    @TempDir Path root;
    @Test void oldGameInputCannotBecomeMicrophoneOrDesktop() throws Exception {
        var file=root.resolve("settings.json");
        for(String mode:List.of("game","both")) {
            Files.writeString(file,"{\"version\":2,\"audioMode\":\""+mode+"\",\"loopback\":\"Microphone Array\"}");
            Settings cfg=ConfigStore.read(file);
            assertEquals("off",cfg.audioMode);
            cfg.microphone="Microphone Array";
            cfg.audioMode="desktop";
            ConfigStore.write(file,cfg);
            Settings desktop=ConfigStore.read(file);
            assertFalse(desktop.mic());
            assertTrue(desktop.game());
            assertEquals(1,desktop.audioTracks());
            desktop.audioMode="desktop_mic";
            assertTrue(desktop.mic());
            assertEquals(2,desktop.audioTracks());
        }
    }
    @Test void requestEndsAtKeyPress() {
        var ring=new ReplayRing(30,5,1<<20);
        for(int i=0;i<217;i++)ring.append(new byte[5],i%30==0);
        var atKey=ring.snapshot(0,207);
        assertEquals(206,atKey.units().getLast().index());
        assertEquals(150,atKey.frames());
        assertEquals(1_900_000_000L,atKey.startNs());
        assertEquals(216,ring.snapshot(0).units().getLast().index());
    }
    @Test void clockFreezesAndPcmMixClamps() {
        Timeline timeline=new Timeline();
        timeline.pause(true,20);
        timeline.pause(true,25);
        assertEquals(20,timeline.time(45));
        timeline.pause(false,50);
        assertEquals(22,timeline.time(52));
        PcmRing input=new PcmRing(3);
        input.write(new byte[]{0,1,0,2,0,100,0,-100},8,100);
        byte[] out=new byte[8];
        assertTrue(input.mix(out,100,200));
        assertArrayEquals(new byte[]{0,0,0,4,-1,127,0,-128},out);
        assertFalse(input.mix(out,110,100));
    }
    @Test void staleFramesAreReleased() throws Exception {
        var queue=new FrameQueue(8);
        queue.submit(queue.acquire(),50);
        queue.submit(queue.acquire(),48);
        queue.submit(queue.acquire(),50);
        queue.submit(queue.acquire(),60);
        assertEquals(2,queue.dropped.sum());
        assertEquals(50,queue.poll().nanos);
        assertEquals(60,queue.poll().nanos);
    }
    @Test void settingsLimitsAndImport() throws Exception {
        var cfg=new Settings();
        cfg.cleanup=true;
        assertThrows(IllegalArgumentException.class,cfg::validate);
        cfg.cleanup=false;
        cfg.resolution="1440p";
        assertThrows(IllegalArgumentException.class,cfg::validate);
        cfg.memoryMiB=192;
        cfg.validate();
        cfg.filename="../escape";
        assertThrows(IllegalArgumentException.class,cfg::validate);
        cfg.filename="{date}";
        cfg.audioMode="game";
        assertThrows(IllegalArgumentException.class,cfg::validate);
        cfg.audioMode="off";
        cfg.ffmpeg=root.resolve("not-installed").toString();
        assertThrows(IOException.class,()->Tools.find(cfg,root));
        cfg.ffmpeg="";
        ConfigStore.write(root.resolve("file.json"),cfg);
        assertEquals(cfg.captureKey(),ConfigStore.read(root.resolve("file.json")).captureKey());
    }
    @Test void failedEncoderLeavesNoOutputAndCanRetry() throws Exception {
        String ff=System.getenv("VCLIP_TEST_FFMPEG");
        Assumptions.assumeTrue(ff!=null);
        var cfg=new Settings();
        cfg.ffmpeg=ff;
        Tools tools=Tools.find(cfg,root);
        var ring=new ReplayRing(30,5,1000);
        ring.append(new byte[]{1,2,3},true);
        assertThrows(IOException.class,()->Muxer.save(tools,cfg,root,ring.snapshot(0),new byte[0],new AtomicBoolean()));
        try(var files=Files.list(root)){assertEquals(0,files.count());}
        assertThrows(IOException.class,()->Processes.run(List.of(ff,"-not_a_real_option"),3));
        assertEquals("libx264",tools.select(cfg,true,s->{}));
    }
    private static void await(java.util.function.BooleanSupplier ready) throws Exception {
        long start=System.nanoTime();
        while (!ready.getAsBoolean()) {
            if(System.nanoTime()-start>20_000_000_000L) fail("Condition timed out");
            Thread.sleep(10);
        }
    }
    @Test void hardwareStallBacksOffWithoutEditingPreferences() {
        var recovery=new ReplayEngine.Recovery();
        var cfg=new Settings();
        cfg.fps=60;
        assertTrue(recovery.backOff("h264_qsv",60,true));
        assertTrue(recovery.software);
        assertEquals(30,recovery.profile(cfg).fps);
        assertTrue(recovery.backOff("libx264",30,true));
        assertEquals(24,recovery.profile(cfg).fps);
        assertFalse(recovery.backOff("libx264",24,true));
        assertEquals(60,cfg.fps);
        recovery.reset();
        assertFalse(recovery.software);
        assertEquals(60,recovery.profile(cfg).fps);
    }

    @Test void overloadRestartsAtLowerRateAcrossWorldChanges() throws Exception {
        String ff=System.getenv("VCLIP_TEST_FFMPEG");
        Assumptions.assumeTrue(ff!=null);
        var cfg=new Settings();
        cfg.fps=60;
        cfg.quality="high";
        cfg.encoderType="software";
        cfg.ffmpeg=ff;
        ConfigStore.write(root.resolve("config/vclip.json"),cfg);
        try (var engine=new ReplayEngine(root)) {
            engine.world(true,false);
            await(()->engine.live()!=null);
            var first=engine.live().video();
            long start=System.nanoTime();
            first.frames.submit(first.frames.acquire(),start);
            await(()->first.submitted()==1);
            first.frames.submit(first.frames.acquire(),start+3_000_000_000L);
            await(()->engine.live()!=null && engine.live().video()!=first);
            var recovered=engine.live().video();
            assertEquals(30,recovered.cfg.fps);
            assertEquals(60,engine.settings().fps);
            for(int i=0;i<40;i++){
                int target=i;
                await(()->recovered.submitted()>=target);
                recovered.frames.submit(recovered.frames.acquire(),start+Math.round(i*1e9/30));
            }
            await(()->recovered.ring.seconds()>1);
            engine.world(true,true);
            engine.save();
            await(()->!engine.saving());
            assertEquals(1,Storage.scan(cfg.folder(root)).size());
            engine.levelChanged();
            engine.world(true,false);
            await(()->engine.live()!=null && engine.live().video()!=recovered);
            assertEquals(30,engine.live().video().cfg.fps);
            engine.retry();
            await(()->engine.live()!=null && engine.live().video().cfg.fps==60);
        }
    }

    @Test void repairEncoderAndSaveWhilePaused() throws Exception {
        String ff=System.getenv("VCLIP_TEST_FFMPEG");
        Assumptions.assumeTrue(ff!=null);
        var cfg=new Settings();
        cfg.resolution="custom";
        cfg.customWidth=320;
        cfg.customHeight=180;
        cfg.encoderType="software";
        cfg.ffmpeg=root.resolve("missing").toString();
        ConfigStore.write(root.resolve("config/vclip.json"),cfg);
        try (var engine=new ReplayEngine(root)) {
            engine.world(true,false);
            await(()->engine.status().equals("Encoder error"));
            assertNull(engine.live());
            cfg.ffmpeg=ff;
            engine.apply(cfg);
            await(()->engine.live()!=null);
            var live=engine.live();
            long start=live.timeline().time(System.nanoTime());
            for (int i=0;i<50;i++) {
                int target=i;
                await(()->live.video().submitted()>=target);
                var frame=live.video().frames.acquire();
                live.video().frames.submit(frame,start+Math.round(i*1e9/cfg.fps));
            }
            await(()->live.video().ring.seconds()>1);
            engine.world(true,true);
            assertEquals("Paused",engine.status());
            engine.save();
            await(()->!engine.saving());
            assertEquals(1,Storage.scan(cfg.folder(root)).size());
            engine.world(false,false);
            await(()->engine.live()==null);
        }
    }
}
