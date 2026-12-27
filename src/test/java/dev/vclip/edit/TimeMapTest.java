package dev.vclip.edit;

import dev.vclip.encoder.*;
import dev.vclip.storage.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import static org.junit.jupiter.api.Assertions.*;
import static dev.vclip.edit.Cut.*;
import static dev.vclip.edit.Cut.Param.*;

class TimeMapTest {
    @TempDir Path root;
    Part part=new Part(new Source("timing.mp4",0,45,4*SECOND,true),0,0,0,4*SECOND,Map.of());

    @Test void inverseAndEditing()throws Exception{
        for(var curve:Curve.values()){
            var p=part.key(SPEED,0,200,curve,15,98).key(SPEED,2*SECOND,50,Curve.Linear);
            long prev=-1;
            for(long tick=0;tick<=4*SECOND;tick+=100){
                long t=p.timeline(new Key(SPEED,tick,100,Curve.Linear));
                assertTrue(t>prev);
                assertEquals(tick,p.sourceAt(t),1);
                prev=t;
            }
            assertEquals(4*SECOND,p.sourceEnd(),1);
            var q=p.key(X,p.length()/3,30,Curve.Bezier,42,84);
            var key=q.keys().getLast();
            var r=q.transfer(key,p.length()/2,true);
            assertEquals(4,r.keys().size());
            assertThrows(IllegalArgumentException.class,()->r.transfer(key,p.length()/2,false));
            assertEquals(3,q.transfer(key,p.length()/2,false).keys().size());
            assertEquals(p,q.remove(key));
            var c=Cut.start(q.source(),30).replace(0,q);
            var split=c.split(0,SECOND);
            assertEquals(c,split.join(0));
            assertEquals(c.duration(),c.freeze(0,SECOND,SECOND).duration());
            assertEquals(4*SECOND,p.clear(SPEED).length(),1);
            var projects=new Projects(root);
            projects.write(curve.name(),split,false);
            assertEquals(split,projects.read(curve.name()));
        }
    }
    @Test void curvesRespectLocksAndBounds(){
        var p=part.ramp(200,50,200);
        assertEquals(5*SECOND,p.length());
        assertEquals(2*SECOND,p.sourceAt(p.length()/2));
        assertEquals(50,p.sample(SPEED,p.length()/2));
        // The end of a trimmed ramp can lie between two source ticks.
        // Editing a different channel must preserve it exactly.
        for(long end=2*SECOND;end<2*SECOND+12;end++){
            var trimmed=p.range(0,end);
            assertEquals(end,trimmed.key(X,0,25,Curve.Linear).length());
        }
        var c=Cut.start(part.source(),30);
        var more=c.replace(-1,part.place(0,4*SECOND));
        assertThrows(IllegalArgumentException.class,()->more.replace(0,p));
        assertThrows(IllegalArgumentException.class,()->c.track(0,new Track(true,false,false,false)).freeze(0,0,SECOND));
        assertThrows(IllegalArgumentException.class,()->part.key(X,0,30,Curve.Bezier,-1,75));
        assertThrows(IllegalArgumentException.class,()->p.adjust(SPEED,100));
        assertThrows(IllegalArgumentException.class,()->c.freeze(0,3*SECOND,2*SECOND));
    }
    private static byte[] decode(Tools tools,Path path,String... flags)throws Exception{
        var command=new ArrayList<>(List.of(tools.ffmpeg(),"-v","error","-xerror","-i",path.toString()));
        Collections.addAll(command,flags);
        command.add("pipe:1");
        Process p=new ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.INHERIT).start();
        try{
            byte[] bytes=p.getInputStream().readAllBytes();
            assertEquals(0,p.waitFor());
            return bytes;
        }finally{p.destroyForcibly();}
    }
    private Path export(Tools tools,Cut cut,Storage.Entry media,String label)throws Exception{
        try(var job=new MovieExport()){
            var out=new AtomicReference<Path>();
            job.start(tools,List.of(media),cut,new MovieExport.Profile(320,180,30,2,128,false),root,label,out::set);
            for(int i=0;i<1200&&job.running;i++)Thread.sleep(20);
            assertNotNull(out.get(),job.status);
            return out.get();
        }
    }
    @EnabledIfEnvironmentVariable(named="VCLIP_EDIT_FFMPEG",matches=".+")
    @Test void uhdHighRateAnimation()throws Exception{
        // The alternating source detects held frames. The envelope verifies the
        // animated grade on moving footage, independent of the container rate.
        var exe=Path.of(System.getenv("VCLIP_EDIT_FFMPEG"));
        var tools=new Tools(exe.toString(),exe.resolveSibling(exe.getFileName().toString().replace("ffmpeg","ffprobe")).toString());
        Path input=root.resolve("alternating.mp4");
        Processes.run(List.of(tools.ffmpeg(),"-v","error","-f","lavfi","-i",
                "color=black:s=3840x2160:r=120,drawbox=c=gray:t=fill:enable='mod(n,2)'",
                "-frames:v","24","-c:v","libx264","-preset","ultrafast","-threads","2",input.toString()),35);
        var media=Storage.inspect(input);
        var c=Cut.start(Source.from(media,MediaInfo.probe(tools,input)),120);
        var p=c.parts().getFirst().key(BRIGHTNESS,0,0,Curve.Linear)
                .key(BRIGHTNESS,c.duration(),25,Curve.Linear);
        try(var job=new MovieExport()){
            var out=new AtomicReference<Path>();
            job.start(tools,List.of(media),c.replace(0,p),new MovieExport.Profile(3840,2160,120,80,128,false),
                    root,"fast",out::set);
            for(int i=0;i<3000&&job.running;i++)Thread.sleep(20);
            assertNotNull(out.get(),job.status);
            var info=MediaInfo.probe(tools,out.get());
            assertEquals(3840,info.width());
            assertEquals(2160,info.height());
            assertEquals(120,info.fps(),.001);
            var samples=decode(tools,out.get(),"-vf","scale=1:1","-pix_fmt","gray","-f","rawvideo");
            assertEquals(24,samples.length);
            for(int i=0;i<samples.length;i++)
                assertEquals(i%2==1,(samples[i]&255)>100,"Flash cadence at frame "+i);
            assertTrue((samples[22]&255)-(samples[0]&255)>50,"Brightness ramp lost");
        }
    }
    @EnabledIfEnvironmentVariable(named="VCLIP_EDIT_FFMPEG",matches=".+")
    @Test void synchronizedFlashes()throws Exception{
        var exe=Path.of(System.getenv("VCLIP_EDIT_FFMPEG"));
        var tools=new Tools(exe.toString(),exe.resolveSibling(exe.getFileName().toString().replace("ffmpeg","ffprobe")).toString());
        var source=root.resolve("timing.mp4");
        Processes.run(List.of(tools.ffmpeg(),"-v","error","-f","lavfi","-i",
                "color=black:s=320x180:r=30,drawbox=c=white:t=fill:enable='gte(mod(t,1),0.5)'",
                "-f","lavfi","-i","aevalsrc='if(gte(mod(t,1),0.5),0.5*sin(440*2*PI*t),0)':s=48000",
                "-t","4","-c:v","libx264","-c:a","aac",source.toString()),20);
        var media=Storage.inspect(source);
        var c=Cut.start(Source.from(media,MediaInfo.probe(tools,source)),30);
        var p=c.parts().getFirst().ramp(200,50,200);
        var clip=c.replace(0,p);
        var out=export(tools,clip,media,"curve");
        var video=decode(tools,out,"-vf","scale=1:1","-an","-pix_fmt","gray","-f","rawvideo");
        var audio=decode(tools,out,"-vn","-ar","48000","-ac","1","-f","s16le");
        assertEquals(150,video.length);
        assertEquals(5*96000,audio.length,2048);
        for(int i=0;i<4;i++){
            long tick=i*SECOND+SECOND/2;
            double when=p.timeline(new Key(SPEED,tick,100,Curve.Linear))/(double)SECOND;
            int v=Math.max(0,(int)((when-.18)*30)),a=Math.max(0,(int)((when-.18)*48000));
            while(v<video.length&&(video[v]&255)<120)v++;
            while(a<audio.length/2&&Math.abs(audio[2*a+1])<8)a++;
            System.out.printf(Locale.ROOT,"Source %.2f s, expected %.4f s, video %.4f s, audio %.4f s%n",tick/(double)SECOND,when,v/30.,a/48000.);
            assertEquals(when,v/30.,.04);
            assertEquals(when,a/48000.,.06);
            assertEquals(v/30.,a/48000.,.065);
        }
        // Seek through the middle of the ramp. Verify a partial graph with a nonzero in point.
        try(var stream=new BatchStream(tools,clip,Map.of(p.source(),source),Span.plan(clip,2*SECOND,30,6,false),
                320,180,30,false,false,false,false)){
            byte[] frame=new byte[320*180*3/2];
            for(int i=0;i<90;i++){
                assertEquals(frame.length,stream.readNBytes(frame,0,frame.length));
                if(i==0||i==25||i==45)assertEquals((video[60+i]&255)>128,(frame[0]&255)>128);
            }
            assertEquals(-1,stream.read());
        }
        var held=export(tools,c.freeze(0,3*SECOND/4,SECOND),media,"hold");
        var freeze=decode(tools,held,"-vf","scale=1:1","-an","-pix_fmt","gray","-f","rawvideo");
        assertEquals(120,freeze.length);
        assertTrue((freeze[38]&255)>150);
        var silence=decode(tools,held,"-vn","-ar","48000","-ac","1","-f","s16le");
        for(int i=76000;i<79000;i++)assertTrue(Math.abs(silence[i*2+1])<3);
    }
}
