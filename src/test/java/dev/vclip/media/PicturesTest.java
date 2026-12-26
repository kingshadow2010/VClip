package dev.vclip.media;

import dev.vclip.config.Settings;
import dev.vclip.storage.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class PicturesTest {
    @TempDir Path root;
    private BufferedImage source(){
        var image=new BufferedImage(640,360,BufferedImage.TYPE_INT_RGB);
        image.setRGB(0,0,0xffff0000);
        image.setRGB(639,359,0xff0000ff);
        return image;
    }
    @Test void losslessAndBounded()throws Exception{
        var source=source();
        Path first=Pictures.save(source,root,"still",0);
        Path second=Pictures.save(source,root,"still",0);
        assertNotEquals(first,second);
        var read=Pictures.read(first,8192).pixels();
        assertEquals(0xffff0000,read.getRGB(0,0));
        assertEquals(0xff0000ff,read.getRGB(639,359));
        var thumb=Pictures.read(first,320);
        assertEquals(640,thumb.width());
        assertEquals(180,thumb.pixels().getHeight());
        var jpg=Pictures.save(Pictures.fit(source,480),root,"still",90);
        assertEquals(480,Pictures.read(jpg,8192).width());
        assertTrue(Storage.scan(root).isEmpty());
        assertThrows(IOException.class,()->Pictures.save(source,root,"../escape",0));
        assertThrows(IOException.class,()->Pictures.read(Files.writeString(root.resolve("bad.png"),"bad"),320));
        assertThrows(IOException.class,()->Pictures.check(8000,8000));
        try(var files=Files.list(root)){assertFalse(files.anyMatch(p->p.toString().endsWith(".part")));}
    }
    @Test void catalogProtectsChangesAndPaths()throws Exception{
        var folder=root.resolve("exports");
        var first=Pictures.save(source(),root,"Alpha",0);
        var second=Pictures.save(source(),root,"Beta",0);
        var third=Pictures.save(source(),folder,"test",85);
        var all=Catalog.collect(List.of(),root,folder);
        assertEquals(3,all.size());
        assertEquals(1,Catalog.search(all,"","Newest first","Exports",folder).size());
        assertEquals(first,Catalog.search(all,"alP","Largest first","Images",folder).getFirst().path());
        var file=Catalog.inspect(first);
        assertThrows(IOException.class,()->Catalog.rename(file,"../file",List.of(root)));
        assertThrows(IOException.class,()->Catalog.rename(file,"Beta",List.of(root)));
        assertThrows(IOException.class,()->Catalog.delete(all,List.of(root)));
        assertTrue(Files.exists(first)&&Files.exists(second)&&Files.exists(third));
        Files.writeString(second,"changed");
        assertThrows(IOException.class,()->Catalog.delete(all,List.of(root,folder)));
        assertTrue(Files.exists(first)&&Files.exists(third));
        Catalog.rename(file,"Delta",List.of(root));
        assertTrue(Files.exists(root.resolve("Delta.png")));
        Catalog.delete(List.of(Catalog.inspect(third)),List.of(folder));
        assertFalse(Files.exists(third));
    }
    @Test void olderConfigGetsLosslessDefaults(){
        var cfg=Settings.JSON.fromJson("{\"version\":2}",Settings.class).validate();
        assertEquals("png",cfg.shotFormat);
        assertEquals(0,cfg.shotEdge);
        cfg.jpegQuality=0;
        assertThrows(IllegalArgumentException.class,cfg::validate);
    }
}
