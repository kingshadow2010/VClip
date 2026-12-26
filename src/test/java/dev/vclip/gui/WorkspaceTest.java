package dev.vclip.gui;

import dev.vclip.ReplayEngine;
import dev.vclip.config.*;
import dev.vclip.storage.*;
import java.awt.image.BufferedImage;
import java.nio.file.*;
import java.util.function.BooleanSupplier;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import static org.junit.jupiter.api.Assertions.*;

/** Opt in only with an isolated benchmark directory containing gameplay and a screenshot. */
@EnabledIfEnvironmentVariable(named="VCLIP_STUDIO_SAMPLES",matches=".+")
class WorkspaceTest {
    @TempDir Path root;
    Studio ui;
    BufferedImage canvas=new BufferedImage(1280,720,BufferedImage.TYPE_INT_ARGB);
    void render(){
        var g=canvas.createGraphics();
        try{ui.draw(g,canvas.getWidth(),canvas.getHeight(),0,0,"F8");}finally{g.dispose();}
    }
    void capture(String file)throws Exception{
        render();
        ImageIO.write(canvas,"png",Files.createDirectories(Path.of("build","review")).resolve(file+".png").toFile());
    }
    void click(int x,int y){render();ui.click(x,y);}
    static void await(BooleanSupplier ok)throws Exception{
        for(int i=0;i<900&&!ok.getAsBoolean();i++)Thread.sleep(20);
        assertTrue(ok.getAsBoolean());
    }
    void copy(Path folder,String dir,String pattern)throws Exception{
        var target=Files.createDirectories(root.resolve(dir));
        try(var files=Files.newDirectoryStream(folder.resolve(dir),pattern)){
            Path sample=null;
            for(var file:files)if(sample==null||Files.size(file)<Files.size(sample))sample=file;
            assertNotNull(sample);Files.copy(sample,target.resolve(sample.getFileName()));
        }
    }
    @Test void editInStudio()throws Exception{
        var input=Path.of(System.getenv("VCLIP_STUDIO_SAMPLES"));
        copy(input,"clips","VClip-*.mp4");
        copy(input,"screenshots/vclip","VClip-*.png");
        var cfg=new Settings();cfg.recordingEnabled=false;cfg.ffmpeg=System.getenv("VCLIP_EDIT_FFMPEG");
        ConfigStore.write(root.resolve("config/vclip.json"),cfg);
        try(var engine=new ReplayEngine(root)){
            await(()->engine.library.media.size()==2&&engine.library.tools()!=null);
            ui=new Studio(engine,()->{},()->{});
            try{
                click(64,179);
                var library=engine.library;
                var mov=library.media.stream().filter(e->!Catalog.still(e.path())).findFirst().orElseThrow();
                await(()->library.detail(mov)!=null);
                assertNotNull(library.detail(mov).info(),library.detail(mov).error());
                int index=library.media.indexOf(mov);
                click(477+344*(1-index),381);click(640,311);
                assertNotNull(ui.photo);
                await(()->!ui.photo.session.loading);
                click(220,220);ui.drag(610,362);ui.release(790,480);
                await(()->!ui.photo.session.loading);
                assertTrue(ui.photo.session.changed());
                ui.history(true);await(()->!ui.photo.session.loading);
                ui.history(false);await(()->!ui.photo.session.loading);
                ui.movieKey("Save");ui.input("Landscape");ui.submit();
                await(()->!ui.photo.session.saving);
                assertEquals("Landscape",ui.photo.session.name,ui.photo.session.error);
                await(()->library.recentPhotos.contains("Landscape"));
                ui.escape();click(618,147);click(640,395);
                await(()->{render();return ui.photo!=null;});
                await(()->!ui.photo.session.loading);
                assertTrue(ui.photo.session.undoable());
                assertFalse(ui.photo.session.changed());
                capture("photo-studio");
                ui.escape();
                assertNull(ui.photo);
                capture("media-studio");
                click(477+344*index,381);click(640,311);
                assertNotNull(ui.movie);
                var s=ui.movie.s;
                await(()->!s.player.loading);
                assertNotNull(s.player.frame,s.status);
                click(512,522);click(141,436);
                assertEquals(2,s.cut().parts().size());
                click(777,557);ui.drag(777,593);ui.release(777,593);
                assertEquals(1,s.cut().parts().get(1).lane(),s.status);
                ui.history(true);
                assertEquals(0,s.cut().parts().get(1).lane());
                ui.history(false);ui.movieKey("Mark");
                await(()->!s.player.loading);
                capture("video-studio");
                canvas=new BufferedImage(960,600,BufferedImage.TYPE_INT_ARGB);
                capture("video-compact");
                canvas=new BufferedImage(1280,720,BufferedImage.TYPE_INT_ARGB);
                ui.movieKey("Save");ui.input("Forest");ui.submit();
                await(()->!s.writing);
                assertTrue(s.status.startsWith("Saved"),s.status);
                assertEquals(s.cut(),library.projects().read("Forest"));
                click(1190,27);click(640,248);
                await(()->!s.export.running);
                assertTrue(s.export.status.startsWith("Saved"),s.export.status);
                await(()->library.media.size()==3);
                ui.escape();assertNull(ui.movie);
                await(()->library.recent.contains("Forest"));
                click(618,147);
                var names=library.recent;
                click(640,(720-78-(names.size()+library.recentPhotos.size())*43)/2+74+43*names.indexOf("Forest"));
                await(()->{render();return ui.movie!=null;});
                assertEquals(s.cut(),ui.movie.s.cut());
            }finally{ui.dispose();}
        }
    }
}
