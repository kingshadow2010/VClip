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
    @Test void longCutsPreserveOrderHistoryAndRecovery()throws Exception{
        var store=new Projects(dir);
        var source=new Source("source.mp4",1,1,LIMIT,true);
        for(int count:new int[]{100,256,500,1000}){
            var history=new History(Cut.start(source,30));
            for(int i=1;i<count;i++)
                history.apply(history.current().split(i-1,i*SECOND));
            var result=history.current();
            assertEquals(count,result.parts().size());
            history.step(true);assertEquals(count-1,history.current().parts().size());
            history.step(false);assertEquals(result,history.current());
            for(String name:List.of("long",Projects.RECOVERY)){
                store.write(name,result,true);
                var reopened=store.read(name);
                assertEquals(result,reopened);
                long seek=(count-1)*SECOND;
                assertEquals(seek,Span.plan(reopened,seek,30,8,true).getFirst().from());
                assertEquals(LIMIT,Span.plan(reopened,0,30,8,false).getLast().end());
            }
        }
    }
    @Test void linkedEditsAreAtomic()throws Exception{
        var c=initial().split(0,SECOND).split(1,2*SECOND);
        var ids=java.util.Set.of(0,1);
        var group=c.link(ids,true);
        assertEquals(ids,group.members(0));
        assertThrows(IllegalArgumentException.class,()->group.move(ids,SECOND,0)); // collides with third
        var moved=group.move(ids,SECOND,1);
        assertEquals(2*SECOND,moved.parts().get(1).start());
        assertEquals(1,moved.parts().get(0).lane());
        assertEquals(1,moved.remove(ids).parts().size());
        assertEquals(c,group.link(ids,false));
        var tracks=moved.trackGroup(1,2).track(2,new Track(true,false,true,false));
        assertTrue(tracks.tracks().get(1).mute());
        assertThrows(IllegalArgumentException.class,()->tracks.move(ids,0,-1));
        assertThrows(IllegalArgumentException.class,()->tracks.remove(ids));
        var unlinked=tracks.trackGroup(1,-1).track(2,new Track(false,false,false,false));
        assertTrue(unlinked.tracks().get(1).locked());
        var store=new Projects(dir);
        store.write("groups",tracks,false);
        assertEquals(tracks,store.read("groups"));
        assertEquals(ids,store.read("groups").members(1));
        assertEquals(3,group.split(0,group.frame()).members(0).size());
    }
    @Test void windowsStayBoundedAndKeepOneClock()throws Exception{
        var source=new Source("test.mp4",1,1,LIMIT,true);
        var full=Cut.start(source,120);
        for(int i=1;i<256;i++)full=full.split(i-1,i*(LIMIT/256));
        var project=full;
        var store=new Projects(dir);
        store.write("hour",project,false);
        assertEquals(project,store.read("hour"));
        assertEquals(257,project.split(0,project.frame()).parts().size());
        long seek=project.frame()*47;
        for(int fps:List.of(17,24,30,48,59,60,120)){
            var spans=Span.plan(project,seek,fps,8,false);
            long frame=0,tick=seek,total=0;
            for(var span:spans){
                assertEquals(tick,span.from());assertEquals(frame,span.first());
                assertTrue(span.end()>span.from());
                assertTrue(project.parts().stream().filter(p->p.start()<span.end()&&p.end()>span.from()).count()<=8);
                frame+=span.frames();tick=span.end();total+=span.samples();
            }
            assertEquals(LIMIT,tick);
            assertEquals(Math.ceilDiv((LIMIT-seek)*fps,SECOND),frame);
            assertEquals(Math.round((LIMIT-seek)*48_000./SECOND),total);
        }
        var clip=initial().parts().getFirst();
        var stack=initial().replace(-1,clip.place(1,0),clip.place(2,0));
        assertThrows(IllegalArgumentException.class,()->Span.plan(stack,0,30,2,false));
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
    @Test void precisionEditsPreserveNeighborsAndRespectLocks()throws Exception{
        var c=initial().split(0,SECOND).split(1,3*SECOND).moreTracks();
        var mid=c.parts().get(1);
        var slide=c.precision(1,Tool.Slide,3);
        assertEquals(SECOND+3*c.frame(),slide.parts().get(0).end());
        assertEquals(mid.offset(),slide.parts().get(1).offset());
        assertEquals(c.duration(),slide.duration());
        assertEquals(c,slide.precision(1,Tool.Slide,-3));
        assertEquals(mid.offset()+c.frame(),c.precision(1,Tool.Slip,1).parts().get(1).offset());
        assertEquals(mid.length()-c.frame(),c.precision(1,Tool.Roll,-1).parts().get(1).length());
        assertEquals(3*SECOND,c.ripple(1).duration());
        assertThrows(IllegalArgumentException.class,()->c.precision(1,Tool.Slide,120));
        assertThrows(IllegalArgumentException.class,()->c.track(0,new Track(true,false,false,false)).ripple(1));
        var project=c.replace(-1,mid.place(4,SECOND),mid.place(7,SECOND));
        var store=new Projects(dir);
        store.write("Tracks",project,false);
        assertEquals(project,store.read("Tracks"));
        assertEquals("V3",laneName(4));assertEquals("A4",laneName(7));
    }
    @Test void fullTimelineRoundTripsWithoutFrameDrift()throws Exception{
        var cut=Cut.start(new Source("hour.mp4",1,1,LIMIT,true),120);
        for(int i=1;i<8;i++)cut=cut.moreTracks();
        for(int i=1;i<24;i++)cut=cut.split(i-1,i*(LIMIT/24));
        for(int i=1;i<24;i++){
            var part=cut.parts().get(i);
            cut=cut.replace(i,part.place(i+8,part.start()));
        }
        for(int i=0;i<128;i++)cut=cut.mark(i*cut.frame());
        var full=cut;
        assertEquals(LIMIT,full.duration());
        assertEquals(432000L,full.duration()/full.frame());
        assertThrows(IllegalArgumentException.class,full::moreTracks);
        assertEquals(25,full.split(0,full.frame()).parts().size());
        assertThrows(IllegalArgumentException.class,()->full.mark(LIMIT-full.frame()));
        var store=new Projects(dir);
        store.write("Long timeline",full,false);
        assertEquals(full,store.read("Long timeline"));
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
