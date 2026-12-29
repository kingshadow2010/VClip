package dev.vclip.gui;

import dev.vclip.ReplayEngine;
import dev.vclip.config.*;
import java.awt.image.BufferedImage;
import java.nio.file.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class StudioTest {
    @TempDir Path root;
    private Studio ui;
    private static final boolean WINDOWS = System.getProperty("os.name").startsWith("Windows");
    private BufferedImage image=new BufferedImage(1280,720,BufferedImage.TYPE_INT_ARGB);
    private void render(){
        var g=image.createGraphics();
        try{ui.draw(g,image.getWidth(),image.getHeight(),0,0,"F8");}finally{g.dispose();}
    }
    private void click(int x,int y){render();ui.click(x,y);}
    private void page(int i){click(29,switch(i){case 0->80;case 1->134;case 5->image.getHeight()-188;case 6->image.getHeight()-34;case 7->image.getHeight()-127;default->image.getHeight()==600?232+44*(i-2):242+54*(i-2);});assertEquals(i,ui.page);}
    private void type(int y,String value) {
        click(1100,y);
        assertTrue(ui.editing(),"Missing editor at "+y);
        ui.input(value);
        ui.submit();
    }
    private static void await(java.util.function.BooleanSupplier done) throws Exception {
        for(int i=0;i<300 && !done.getAsBoolean();i++) Thread.sleep(10);
        assertTrue(done.getAsBoolean());
    }
    @Test void sidebarReflowsWithoutHidingTools()throws Exception{
        var cfg=new Settings();
        cfg.recordingEnabled=false;
        ConfigStore.write(root.resolve("config/vclip.json"),cfg);
        try(var engine=new ReplayEngine(root)){
            ui=new Studio(engine,()->{},()->{});
            render();
            assertEquals(82,ui.x);
            click(964,26);render();
            assertEquals(198,ui.x);
            click(99,242);render();
            assertEquals(2,ui.page);
            click(146,26);render();
            assertEquals(82,ui.x);
            image=new BufferedImage(1366,768,BufferedImage.TYPE_INT_ARGB);
            render();
            assertEquals(82,ui.x);
            click(1048,27);render();
            assertEquals(198,ui.x);
            image=new BufferedImage(960,600,BufferedImage.TYPE_INT_ARGB);
            render();
            assertEquals(82,ui.x);
            click(29,356);render();
            assertTrue(ui.screenshots());
            click(29,134);render();
            assertFalse(ui.screenshots());
        }
    }

    @Test void settingsAndLibraryActions() throws Exception {
        var cfg=new Settings();
        cfg.recordingEnabled=false;
        ConfigStore.write(root.resolve("config/vclip.json"),cfg);
        Path clip=Files.createDirectories(root.resolve("clips")).resolve("remove-me.mp4");
        Files.writeString(clip,"unreadable test fixture");
        try(var engine=new ReplayEngine(root)){
            await(()->!engine.settings().recordingEnabled && engine.library.index.entries().size()==1);
            ui=new Studio(engine,()->{},()->{});
            var opened=new java.util.ArrayList<Path>();
            ui.openFile=opened::add;
            click(1160,26);
            assertFalse(engine.saving());
            click(29,134);
            assertEquals(1,ui.page);
            click(1100,100);
            click(1190,101);
            click(300,210);
            click(410,378);
            assertEquals(java.util.List.of(clip.getParent(),clip,clip.getParent()),opened);
            click(442,378);
            assertNotNull(ui.modal);
            ui.escape();
            assertTrue(Files.exists(clip));
            click(442,378);
            ui.submit();
            await(()->!Files.exists(clip));
            page(2);
            click(1100,342);click(610,466);
            assertEquals(120,ui.draft.fps);
            click(1100,342);click(610,380);
            assertEquals(48,ui.draft.fps);
            click(1100,407);click(610,401);
            assertEquals("high",ui.draft.quality);
            type(472,"6.5");
            assertEquals("custom",ui.draft.quality);
            assertEquals(6500,ui.draft.kbps());
            click(1100,537);click(610,422);
            assertEquals("software",ui.draft.encoderType);
            assertTrue(ui.draft.resetAfterSave);
            click(1100,602);
            assertFalse(ui.draft.resetAfterSave);
            page(3);
            click(1100,147);click(610,400);
            assertTrue(ui.draft.mic());
            type(277,"75");
            assertEquals(75,ui.draft.micGain);
            click(1100,147);click(610,WINDOWS ? 315 : 359);
            assertEquals("off",ui.draft.audioMode);
            page(4);type(212,"3");
            assertEquals(3,ui.draft.threads);
            page(5);
            type(212,"second folder");
            type(277,"Gameplay {time}");
            type(407,"14");
            click(1100,472);
            assertTrue(ui.draft.cleanup);
            click(1200,685);
            assertNotNull(ui.modal);
            ui.escape();
            click(1100,472);
            page(6);
            click(1100,212);
            type(277,"7");
            type(455,root.resolve("ffmpeg").toString());
            click(1100,520);
            for(int i=0;i<6;i++)ui.wheel(-1);
            render();
            click(1100,650-ui.scroll);
            assertTrue(ui.draft.verbose);
            click(1200,685);
            await(()->!engine.applying() && engine.settings().verbose);
            var saved=ConfigStore.read(root.resolve("config/vclip.json"));
            assertFalse(saved.showNotifications);
            assertEquals(7,saved.noticeSeconds);
            assertEquals("second folder",saved.outputDirectory);
            assertEquals("Gameplay {time}",saved.filename);
            assertEquals(14,saved.retentionDays);
            render();render();
            click(1100,715-ui.scroll);
            assertNotNull(ui.modal);ui.submit();
            await(()->Files.isRegularFile(root.resolve("config/vclip-transfer.json")));
            click(1100,780-ui.scroll);
            await(()->ui.imported!=null);
            render();
            assertTrue(ui.edited);
            assertEquals(saved.ffmpeg,ui.draft.ffmpeg);
        }
    }
    @Test void applyFailurePreservesDraftAndDetailsAreReadOnly() throws Exception {
        var cfg=new Settings();
        cfg.recordingEnabled=false;
        Path file=root.resolve("config/vclip.json");
        ConfigStore.write(file,cfg);
        try(var engine=new ReplayEngine(root)){
            for(int i=0;i<100 && engine.settings().recordingEnabled;i++)Thread.sleep(20);
            ui=new Studio(engine,()->{},()->{});
            ui.details("Test","A long diagnostic");
            ui.backspace();ui.input("invalid edit");
            assertEquals("A long diagnostic",ui.selected());
            ui.submit();
            // A directory at the file destination simulates a failed replacement.
            Files.move(file,root.resolve("original.json"));
            Files.createDirectory(file);
            ui.draft.fps=48;
            ui.apply();
            for(int i=0;i<200 && engine.applying();i++)Thread.sleep(10);
            assertTrue(ui.edited);
            assertEquals(30,engine.settings().fps);
            assertEquals(48,ui.draft.fps);
            Files.delete(file);
            ui.apply();
            for(int i=0;i<200 && engine.applying();i++)Thread.sleep(10);
            assertFalse(ui.edited);
            assertEquals(48,ConfigStore.read(file).fps);
        }
    }
    @Test void interactionAndResizing() throws Exception {
        var cfg=new Settings();
        cfg.recordingEnabled=false;
        ConfigStore.write(root.resolve("config/vclip.json"),cfg);
        AtomicInteger closed=new AtomicInteger(),keys=new AtomicInteger();
        try(var engine=new ReplayEngine(root)){
            for(int i=0;i<100 && engine.settings().recordingEnabled;i++)Thread.sleep(20);
            ui=new Studio(engine,closed::incrementAndGet,keys::incrementAndGet);
            for(int i=0;i<8;i++){page(i);render();}
            page(1);
            click(370,102);
            assertTrue(ui.editing());
            ui.input("test");ui.backspace();ui.selectAll();assertEquals("tes",ui.selected());ui.submit();
            click(940,100);
            assertNotNull(ui.modal);
            ui.escape();
            page(2);
            click(1100,144);assertTrue(ui.draft.recordingEnabled);
            click(1100,210);assertNotNull(ui.modal);
            click(625,380);
            assertEquals(45,ui.draft.clipDurationSeconds);
            click(1100,275);click(610,465);
            assertEquals("custom",ui.draft.resolution);
            click(1100,340);ui.input("1024");ui.submit();
            assertEquals(1024,ui.draft.customWidth);
            page(3);click(1100,150);
            if(WINDOWS){
                click(610,446);
                assertEquals("desktop_mic",ui.draft.audioMode);
            }else{
                click(610,400);
                assertEquals("mic",ui.draft.audioMode);
            }
            click(1100,150);click(610,359);
            assertEquals(WINDOWS ? "desktop" : "off",ui.draft.audioMode);
            assertFalse(ui.draft.mic());
            ui.draft.validate();
            page(4);click(1100,146);ui.input("128");ui.submit();
            assertEquals(128,ui.draft.memoryMiB);
            page(5);click(1100,338);ui.input("2.5");ui.submit();
            assertEquals(2684354560L,ui.draft.maxStorageBytes);
            page(6);click(1100,147);assertFalse(ui.draft.showHudIndicator);
            ui.wheel(-1);render();assertTrue(ui.scroll>0);
            click(1030,685);assertFalse(ui.edited);assertTrue(ui.draft.showHudIndicator);
            click(29,631);assertEquals(1,keys.get());
            image=new BufferedImage(960,600,BufferedImage.TYPE_INT_ARGB);
            for(int i=0;i<8;i++){page(i);render();ui.wheel(-1);render();}
            ui.escape();assertEquals(1,closed.get());
        }
    }

    @Test void homeToolbarHistoryAndCollections() throws Exception {
        var cfg=new Settings();
        cfg.recordingEnabled=false;
        ConfigStore.write(root.resolve("config/vclip.json"),cfg);
        try(var engine=new ReplayEngine(root)){
            await(()->!engine.settings().recordingEnabled);
            ui=new Studio(engine,()->{},()->{});
            click(397,26);click(625,380);
            assertTrue(ui.edited);
            assertEquals(45,ui.draft.clipDurationSeconds);
            assertEquals(30,engine.settings().clipDurationSeconds);
            click(520,27);click(640,380);click(640,422);
            assertEquals(60,ui.draft.fps);
            click(1030,685);
            assertFalse(ui.edited);
            assertEquals(30,ui.draft.fps);
            click(843,417);assertEquals(1,ui.page);
            click(74,27);assertEquals(0,ui.page);
            click(107,27);assertEquals(1,ui.page);
            click(29,404);assertTrue(ui.screenshots());
            click(74,27);assertFalse(ui.screenshots());assertEquals(1,ui.page);
            click(107,27);assertTrue(ui.screenshots());
            page(3);click(910,355);
            assertEquals("mic",ui.draft.audioMode);
            assertEquals("off",engine.settings().audioMode);
            click(1030,685);assertFalse(ui.edited);
            page(0);
            click(1009,26);assertTrue(ui.editing());
            ui.input("house");ui.submit();assertEquals(1,ui.page);
            page(0);render();
            ui.wheel(-1);assertTrue(ui.scroll>0);
            click(1122,85);assertEquals(2,ui.page);assertEquals(0,ui.scroll);
            image=new BufferedImage(960,600,BufferedImage.TYPE_INT_ARGB);
            page(0);render();
            for(int i=0;i<20;i++)ui.wheel(-1);
            render();assertEquals(ui.maxScroll,ui.scroll);
            click(29,364);assertEquals(1,ui.page);
        }
    }

    @Test void desktopRequiresConsentAndDoesNotPersist()throws Exception{
        var cfg=new Settings();
        cfg.recordingEnabled=false;
        ConfigStore.write(root.resolve("config/vclip.json"),cfg);
        try(var engine=new ReplayEngine(root)){
            await(()->!engine.settings().recordingEnabled);
            ui=new Studio(engine,()->{},()->{});
            page(2);
            click(1180,96);click(615,402);
            assertFalse(ui.draft.desktopCapture);
            assertNotNull(ui.modal);
            ui.escape();
            if(System.getProperty("os.name").startsWith("Windows")){
                click(1180,96);click(615,402);render();ui.submit();
                assertTrue(ui.draft.desktopCapture);
                assertNotEquals(cfg.captureKey(),ui.draft.captureKey());
                click(1200,685);
                await(()->!engine.applying()&&engine.settings().desktopCapture);
                assertTrue(engine.settings().copy().desktopCapture);
                assertFalse(ConfigStore.read(root.resolve("config/vclip.json")).desktopCapture);
                click(210,26);click(615,377);click(615,353);
                assertFalse(ui.draft.desktopCapture);
                click(1200,685);
                await(()->!engine.applying()&&!engine.settings().desktopCapture);
            }
            click(29,593);
            assertEquals(7,ui.page);
            click(425,477);
            assertNotNull(ui.modal);
            ui.escape();
            click(74,27);assertEquals(2,ui.page);
            image=new BufferedImage(960,600,BufferedImage.TYPE_INT_ARGB);
            click(29,24);assertEquals(7,ui.page);
            click(700,410);assertNotNull(ui.modal);
        }
    }

    @Test void nativePixelsAtFractionalGuiBounds(){
        for(int pixels:new int[]{720,768,1080,1280,1366,1920,2160,2560,3840}){
            for(int scale=1;scale<=6;scale++){
                int units=Math.ceilDiv(pixels,scale);
                assertEquals(pixels,Surface.projection(pixels,units,scale)*units*scale,.001);
            }
        }
    }
    @Test void keyboardAndSurface() throws Exception {
        var cfg=new Settings();
        cfg.recordingEnabled=false;
        ConfigStore.write(root.resolve("config/vclip.json"),cfg);
        try(var engine=new ReplayEngine(root)){
            await(()->!engine.settings().recordingEnabled);
            ui=new Studio(engine,()->{},()->{});
            render();
            ui.tab(false);ui.tab(false);ui.submit();
            assertEquals(1,ui.page);
            render();ui.tab(false);ui.tab(true);ui.tab(true);
            assertTrue(ui.redraw());
            ui.clearFocus();
            for(int i=0;i<8;i++){
                ui.page=i;
                render();
                var dir=Files.createDirectories(Path.of("build","review"));
                javax.imageio.ImageIO.write(image,"png",dir.resolve("studio-"+i+".png").toFile());
            }
        }
    }
}
