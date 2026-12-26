package dev.vclip.edit;

import dev.vclip.storage.*;
import java.nio.file.*;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;
import static dev.vclip.edit.Cut.*;

class CutTest {
    @TempDir Path dir;
    private Cut initial(){
        return Cut.start(new Source("a.mp4",1,1,5*SECOND,true),60);
    }
    @Test void accurateEditsAndLocks(){
        var c=initial();
        for(int fps:List.of(24,30,48,60,120)){
            var x=Cut.start(c.parts().getFirst().source(),fps);
            assertEquals(SECOND,x.frame()*fps);
            assertEquals(x,x.split(0,13*x.frame()).join(0));
        }
        var p=c.parts().getFirst();
        assertThrows(IllegalArgumentException.class,()->c.replace(-1,p));
        assertThrows(IllegalArgumentException.class,()->c.track(0,new Track(true,false,false,false)).split(0,SECOND));
        var d=c.replace(-1,p.place(2,0)).mark(SECOND);
        assertEquals(SECOND,d.snap(SECOND+201,260,-1));
        var slow=p.adjust(Param.SPEED,50);
        assertEquals(10*SECOND,slow.length());
        assertEquals(SECOND,slow.range(2*SECOND,3*SECOND).offset());
        assertThrows(IllegalArgumentException.class,()->slow.adjust(Param.SPEED,0));
    }
    @Test void historyAndAutosave()throws Exception{
        var h=new History(initial());
        h.apply(h.current().split(0,SECOND));
        var split=h.current();
        h.step(true);
        assertEquals(initial(),h.current());
        h.step(false);
        assertEquals(split,h.current());
        h.step(true);
        h.apply(initial().mark(1));
        assertFalse(h.canRedo());
        var store=new Projects(dir);
        store.write(Projects.RECOVERY,split,true);
        store.write(Projects.RECOVERY,h.current(),true);
        assertEquals(h.current(),store.read(Projects.RECOVERY));
        store.write("Title",split,false);
        assertThrows(FileAlreadyExistsException.class,()->store.write("Title",initial(),false));
        assertEquals(split,store.read("Title"));
        assertEquals(2,store.recent().size());
        assertThrows(IllegalArgumentException.class,()->store.read("../Title"));
        Files.writeString(dir.resolve("Bad.vclip"),"{\"version\":999}");
        assertThrows(java.io.IOException.class,()->store.read("Bad"));
    }
    @Test void cannotOpenUnlistedOrChangedMedia()throws Exception{
        var path=Files.write(dir.resolve("x.mp4"),new byte[]{1});
        var entry=Storage.inspect(path);
        var c=Cut.start(Source.from(entry,new MediaInfo("h264",10,10,10,false,30)),30);
        assertEquals(path,Projects.resolve(c,List.of(entry)).values().iterator().next());
        assertThrows(java.io.IOException.class,()->Projects.resolve(c,List.of()));
        Files.write(path,new byte[]{1,2});
        assertThrows(java.io.IOException.class,()->Projects.resolve(c,List.of(entry)));
    }
}
