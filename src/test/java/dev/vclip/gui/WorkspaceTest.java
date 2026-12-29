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
    @Test void photoTrialPreservesOriginalAndRotatesPixels()throws Exception{
        copy(Path.of(System.getenv("VCLIP_STUDIO_SAMPLES")),"screenshots/vclip","VClip-*.png");
        var cfg=new Settings();cfg.recordingEnabled=false;cfg.ffmpeg=System.getenv("VCLIP_EDIT_FFMPEG");
        ConfigStore.write(root.resolve("config/vclip.json"),cfg);
        try(var engine=new ReplayEngine(root)){
            var library=engine.library;
            await(()->!library.shelves.images().isEmpty());
            var source=library.shelves.images().getFirst();
            byte[] original=Files.readAllBytes(source.path());
            var input=ImageIO.read(source.path().toFile());
            assertNotEquals(input.getWidth(),input.getHeight());
            ui=new Studio(engine,()->{},()->{});
            try{
                var trial=new PhotoTrial();
                trial.notice=source.name();
                for(int i=0;i<400;i++){
                    render();
                    if(trial.advance(ui,i))break;
                    Thread.sleep(40);
                }
                assertEquals(9,trial.step);
                assertArrayEquals(original,Files.readAllBytes(source.path()));
                Path copy=library.exports(cfg).resolve(source.name().replace(".png","-edit.png"));
                var output=ImageIO.read(copy.toFile());
                assertEquals(input.getWidth(),output.getHeight());
                assertEquals(input.getHeight(),output.getWidth());
                for(int y=0;y<input.getHeight();y++)for(int x=0;x<input.getWidth();x++)
                    if(input.getRGB(x,y)!=output.getRGB(input.getHeight()-1-y,x))
                        fail("Rotated image differs at source "+x+", "+y);
            }finally{ui.dispose();}
        }
    }
    @Test void homeCollections()throws Exception{
        Path samples=Path.of(System.getenv("VCLIP_STUDIO_SAMPLES"));
        int total=0;
        for(String dir:java.util.List.of("clips","screenshots/vclip")){
            var target=Files.createDirectories(root.resolve(dir));
            try(var files=Files.newDirectoryStream(samples.resolve(dir),dir.equals("clips")?"VClip-*.mp4":"VClip-*.png")){
                int count=0;
                for(var sample:files){
                    Files.copy(sample,target.resolve(sample.getFileName()),StandardCopyOption.COPY_ATTRIBUTES);
                    total++;
                    if(++count==4)break;
                }
            }
        }
        var cfg=new Settings();cfg.recordingEnabled=false;cfg.ffmpeg=System.getenv("VCLIP_EDIT_FFMPEG");
        ConfigStore.write(root.resolve("config/vclip.json"),cfg);
        try(var engine=new ReplayEngine(root)){
            var library=engine.library;
            int expected=total;
            await(()->library.media.size()==expected&&library.tools()!=null&&!library.shelves.images().isEmpty());
            ui=new Studio(engine,()->{},()->{});
            var opened=new java.util.concurrent.atomic.AtomicReference<Path>();
            ui.openFile=opened::set;
            await(()->library.media.stream().allMatch(e->library.detail(e)!=null));
            for(var e:library.media)assertNotNull(library.detail(e).image(),e.name());
            var video=library.index.entries().getFirst();
            await(()->library.storyboard(video)!=null);
            assertTrue(library.storyboard(video).getWidth()>library.storyboard(video).getHeight());
            capture("home-full");
            click(175,520);
            assertEquals(library.media.getFirst().path(),opened.get());
            click(330,470);
            await(()->library.workspace.starred(library.media.getFirst()));
            render();
            ui.context(175,520);
            assertNotNull(ui.modal);
            ui.escape();
            click(913,101);
            click(640,267);
            await(()->library.workspace.compact());
            click(913,101);
            click(640,310);
            click(640,398);
            await(()->library.workspace.accent().equals("Sky"));
            click(913,101);
            click(640,397);
            await(()->!library.workspace.widgets().contains("Storage"));
            click(913,101);
            click(640,267);
            await(()->!library.workspace.compact());
            render(); // Recompute scroll bounds for the expanded layout before sending wheel input.
            ui.wheel(-1);
            render();
            assertTrue(ui.scroll>0);
            opened.set(null);
            click(29,404);
            // A library refresh can invalidate the first search when entering Screenshots.
            await(()->{
                render();
                if(!library.filtered.equals(library.shelves.images()))return false;
                ui.click(181,250);
                return opened.get()!=null;
            });
            assertEquals(library.shelves.images().getFirst().path(),opened.get());
            click(1200,146); // Favorites
            await(()->{ render();return library.filtered.size()==1; });
            assertTrue(library.workspace.starred(library.filtered.getFirst()));
            click(255,146); // List view
            opened.set(null);
            click(290,196);
            assertEquals(library.filtered.getFirst().path(),opened.get());
            click(1200,146);
            await(()->{ render();return library.filtered.size()==expected; });
            click(370,146);
            click(470,146);
            click(705,146);
            await(()->library.workspace.favorites().size()==Math.min(7,expected));
            click(370,146);
            click(29,593);
            assertEquals(7,ui.page);
            capture("about");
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
                render();
                var library=engine.library;
                var mov=library.media.stream().filter(e->!Catalog.still(e.path())).findFirst().orElseThrow();
                await(()->library.detail(mov)!=null);
                assertNotNull(library.detail(mov).info(),library.detail(mov).error());
                await(()->library.media.stream().allMatch(e->library.detail(e)!=null));
                capture("home");
                canvas=new BufferedImage(960,600,BufferedImage.TYPE_INT_ARGB);
                capture("home-compact");
                canvas=new BufferedImage(1280,720,BufferedImage.TYPE_INT_ARGB);
                click(29,134);
                int index=library.media.indexOf(mov);
                click(378+396*(1-index),381);click(640,311);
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
                ui.escape();click(470,147);click(640,395);
                await(()->{render();return ui.photo!=null;});
                await(()->!ui.photo.session.loading);
                assertTrue(ui.photo.session.undoable());
                assertFalse(ui.photo.session.changed());
                capture("photo-studio");
                ui.escape();
                assertNull(ui.photo);
                capture("media-studio");
                click(378+396*index,381);click(640,311);
                assertNotNull(ui.movie);
                var s=ui.movie.s;
                await(()->!s.player.loading);
                assertNotNull(s.player.frame,s.status);
                render();
                int monitor=ui.movie.monitorX;
                click(276,180);ui.drag(226,180);ui.release(226,180);render();
                assertTrue(ui.movie.monitorX<monitor);
                int before=ui.movie.monitorX;
                click(971,200);ui.drag(900,200);ui.release(900,200);render();
                assertTrue(ui.movie.monitorX<before);
                for(int i=0;i<8;i++){click(70+156*i,75);render();assertNull(ui.modal);}
                click(875,75);
                click(1110,156);ui.drag(1130,156);ui.release(1130,156);
                assertTrue(s.part().value(dev.vclip.edit.Cut.Param.LIFT)>0);
                await(()->!s.player.loading);
                capture("grade-primary");
                click(960,387);
                await(()->!s.player.loading);
                assertTrue(s.beforeGrade);
                click(960,387);assertFalse(s.beforeGrade);
                ui.history(true);
                assertEquals(0,s.part().value(dev.vclip.edit.Cut.Param.LIFT));
                click(1040,122);assertNotNull(ui.modal);
                click(888,555);click(640,378);render();
                assertNull(ui.modal);
                click(1080,190);ui.drag(1110,225);ui.release(1110,225);
                assertTrue(s.part().value(dev.vclip.edit.Cut.Param.LOW_AMOUNT)>0);
                ui.history(true);
                assertEquals(0,s.part().value(dev.vclip.edit.Cut.Param.LOW_AMOUNT));
                click(1040,122);click(640,205);
                await(()->!s.player.loading);
                canvas=new BufferedImage(960,600,BufferedImage.TYPE_INT_ARGB);
                capture("grade-small");
                canvas=new BufferedImage(1280,720,BufferedImage.TYPE_INT_ARGB);
                click(700,75);click(85,207);click(1020,159);assertNotNull(ui.modal);
                click(640,378);
                assertEquals(2,s.part().value(dev.vclip.edit.Cut.Param.MASK));
                await(()->!s.player.loading);
                capture("mask-layer");
                click(85,294);click(1020,159);assertNotNull(ui.modal);
                click(640,378);
                assertEquals(2,s.part().value(dev.vclip.edit.Cut.Param.MASK_B));
                ui.history(true);
                assertEquals(0,s.part().value(dev.vclip.edit.Cut.Param.MASK_B));
                click(85,207);
                canvas=new BufferedImage(960,600,BufferedImage.TYPE_INT_ARGB);
                capture("mask-narrow");
                click(815,120);assertNotNull(ui.modal);ui.escape();
                canvas=new BufferedImage(1280,720,BufferedImage.TYPE_INT_ARGB);
                ui.history(true);
                click(540,74);click(92,204);
                click(1110,155);ui.drag(1150,155);ui.release(1150,155);
                assertTrue(s.part().value(dev.vclip.edit.Cut.Param.GLOW)>0);
                await(()->!s.player.loading);
                capture("finish-layer");
                ui.history(true);
                click(700,75);click(1020,120);assertNotNull(ui.modal);ui.escape();
                click(380,75);click(1010,254);click(1010,380);
                assertNotNull(ui.modal);
                click(640,338);
                assertTrue(s.part().ramped(),s.status);
                await(()->!s.player.loading);
                capture("timing-curve");
                canvas=new BufferedImage(960,600,BufferedImage.TYPE_INT_ARGB);
                capture("timing-small");
                canvas=new BufferedImage(1280,720,BufferedImage.TYPE_INT_ARGB);
                ui.history(true);
                assertFalse(s.part().ramped());
                click(380,75);render();ui.context(400,554);assertNotNull(ui.modal);ui.escape();
                ui.movieKey("Blade");click(512,557);
                assertEquals(2,s.cut().parts().size());
                ui.movieKey("Multi");click(288,557);ui.release(288,557);ui.movieKey("Group");
                assertEquals(2,s.cut().members(0).size(),s.status);
                click(777,557);ui.drag(777,593);ui.release(777,593);
                assertTrue(s.cut().parts().stream().allMatch(p->p.lane()==1),s.status);
                ui.movieKey("Delete");assertTrue(s.cut().parts().isEmpty());
                for(int i=0;i<4;i++)ui.history(true);
                assertEquals(1,s.cut().parts().size());
                assertNotNull(s.part());
                click(512,522);click(141,436);
                assertEquals(2,s.cut().parts().size());
                click(777,557);ui.drag(777,593);ui.release(777,593);
                assertEquals(1,s.cut().parts().get(1).lane(),s.status);
                ui.history(true);
                assertEquals(0,s.cut().parts().get(1).lane());
                ui.history(false);ui.movieKey("Mark");
                await(()->!s.player.loading);
                capture("video-studio");
                click(65,696);click(640,398);
                assertEquals(8,s.cut().tracks().size());
                assertNull(s.part());
                ui.history(true);
                assertEquals(4,s.cut().tracks().size());
                s.selected=1;
                canvas=new BufferedImage(960,600,BufferedImage.TYPE_INT_ARGB);
                capture("video-compact");
                canvas=new BufferedImage(1280,720,BufferedImage.TYPE_INT_ARGB);
                ui.movieKey("Save");ui.input("Forest");ui.submit();
                await(()->!s.writing);
                assertTrue(s.status.startsWith("Saved"),s.status);
                assertEquals(s.cut(),library.projects().read("Forest"));
                click(1190,27);
                // Nine settings entries use the paged layout. Click the centre of the first row.
                click(640,207);
                assertTrue(s.export.running||!s.export.status.isEmpty(),"Export action did not fire");
                await(()->!s.export.running);
                assertTrue(s.export.status.startsWith("Saved"),s.export.status);
                await(()->library.media.size()==3);
                var exported=library.media.stream().filter(e->e.path().getFileName().toString().equals("Forest.mp4"))
                        .findFirst().orElseThrow();
                await(()->library.detail(exported)!=null);
                var detail=library.detail(exported);
                assertNotNull(detail.image(),detail.error());
                assertTrue(detail.info().duration()>0);
                ui.escape();assertNull(ui.movie);
                await(()->library.recent.contains("Forest"));
                click(470,147);
                var names=library.recent;
                click(640,(720-78-(names.size()+library.recentPhotos.size())*43)/2+74+43*names.indexOf("Forest"));
                await(()->{render();return ui.movie!=null;});
                assertEquals(s.cut(),ui.movie.s.cut());
            }finally{ui.dispose();}
        }
    }
}
