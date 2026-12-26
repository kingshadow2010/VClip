package dev.vclip.media;

import dev.vclip.storage.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.awt.image.BufferedImage;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import static dev.vclip.media.Photo.*;
import static org.junit.jupiter.api.Assertions.*;

class PhotoTest {
    @TempDir Path root;
    private BufferedImage source(){
        var image=new BufferedImage(800,400,BufferedImage.TYPE_INT_RGB);
        image.setRGB(0,0,0xffdd0044);
        return image;
    }
    private static void await(PhotoSession session)throws Exception{
        for(int i=0;i<400&&(session.loading||session.saving);i++)Thread.sleep(10);
        assertFalse(session.loading||session.saving);
        assertEquals("",session.error);
    }
    @Test void transformsPreservePixelsAndUndo() throws Exception {
        var path=Pictures.save(source(),root,"input",0);
        byte[] original=Files.readAllBytes(path);
        try(var session=new PhotoSession(Catalog.inspect(path))){
            await(session);
            session.add(Edit.effect(Tool.ROTATE,0));
            await(session);
            assertEquals(400,session.preview.width());
            assertEquals(0xffdd0044,session.preview.pixels().getRGB(399,0));
            session.add(new Edit(Tool.CROP,0,0,"","",List.of(new Point(.5,0),new Point(1,.5))));
            session.add(Edit.effect(Tool.RESIZE,100));
            await(session);
            assertEquals(100,session.preview.width());
            assertEquals(200,session.preview.height());
            session.undo();await(session);
            assertEquals(200,session.preview.width());
            session.redo();await(session);
            var result=new CompletableFuture<Path>();
            session.export(root,0,result::complete);
            var out=result.get(6,TimeUnit.SECONDS);
            await(session);
            assertEquals(200,Pictures.read(out,8192).height());
            assertArrayEquals(original,Files.readAllBytes(path));
            assertFalse(session.changed());
        }
    }
    @Test void preservesPhotoRecipeAndRejectsExternalReferences()throws Exception{
        var original=Catalog.inspect(Pictures.save(source(),root,"forest",0));
        var overlay=Catalog.inspect(Pictures.save(source(),root,"stamp",0));
        try(var library=new Library(root,v->{})){
            library.media=List.of(original,overlay);
            var store=library.projects();
            var stamp=new Edit(Tool.OVERLAY,8,0,overlay.path().toString(),"Dialog",List.of(new Point(.1,.1),new Point(.9,.9)));
            try(var image=new PhotoSession(original,library,null,List.of())){
                image.add(Edit.effect(Tool.ROTATE,0));
                image.add(stamp);
                await(image);
                for(int i=0;i<300&&store.photos().recent().isEmpty();i++)Thread.sleep(10);
                var restored=store.readPhoto(store.photos().recent().getFirst());
                assertEquals(stamp,restored.edits().getLast());
                image.saveProject("Forest",false,()->{});
                await(image);
                assertEquals(List.of("Forest"),store.photos().recent());
                assertEquals(restored,store.readPhoto("Forest"));
                assertFalse(image.changed());
                image.undo();assertTrue(image.changed());image.redo();await(image);
                assertFalse(image.changed());
                assertThrows(java.io.IOException.class,()->restored.resolve(List.of(original)));
                assertThrows(IllegalArgumentException.class,()->new PhotoProject(1,restored.original(),List.of(),restored.edits()));
                assertThrows(IllegalArgumentException.class,()->new PhotoProject(2,restored.original(),List.of(),List.of()));
                assertThrows(FileAlreadyExistsException.class,()->store.writePhoto("Forest",restored,false));
                Files.writeString(overlay.path(),"changed");
                assertThrows(java.io.IOException.class,()->restored.resolve(library.media));
            }
        }
    }
    @Test void graphicsOnlyOmitsBackground()throws Exception{
        var arrow=new Edit(Tool.ARROW,9,0xff1166,"","",List.of(new Point(.1,.5),new Point(.9,.5)));
        var graphic=Photo.graphics(new Pictures.Decoded(source(),800,400),List.of(Edit.effect(Tool.BRIGHTNESS,.3),arrow));
        assertEquals(0,graphic.pixels().getRGB(0,0));
        assertEquals(0xffff1166,graphic.pixels().getRGB(400,200));
    }
    @Test void effectsAndOverlays()throws Exception {
        var path=Pictures.save(source(),root,"photo",0);
        var input=Pictures.read(path,1280);
        for(var op:Tool.values()){
            if(op==Tool.RESIZE)continue;
            var command=new Edit(op,op.ordinal()>=Tool.DRAW.ordinal()?12:.6,0xffffff,
                    op==Tool.OVERLAY?path.toString():"Title","Dialog",List.of(new Point(.1,.2),new Point(.9,.8)));
            var out=Photo.render(input,List.of(command),1280);
            assertNotNull(out.pixels());
            if(op==Tool.BRIGHTNESS)assertTrue((out.pixels().getRGB(99,99)&255)>0);
            if(op==Tool.ARROW)assertEquals(0xffffffff,out.pixels().getRGB(400,200));
        }
        assertEquals(0xff000000,input.pixels().getRGB(400,200));
    }
}
