package dev.vclip.edit;

import dev.vclip.storage.*;
import dev.vclip.encoder.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import static org.junit.jupiter.api.Assertions.*;
import static dev.vclip.edit.Cut.*;

@EnabledIfEnvironmentVariable(named="VCLIP_EDIT_FFMPEG",matches=".+")
class MovieTest {
    @TempDir Path root;
    Tools tools;
    List<Storage.Entry> media;
    Cut cut;
    @BeforeEach void movie()throws Exception{
        var exe=Path.of(System.getenv("VCLIP_EDIT_FFMPEG"));
        tools=new Tools(exe.toString(),exe.resolveSibling(exe.getFileName().toString().replace("ffmpeg","ffprobe")).toString());
        var source=root.resolve("studio sample.mp4");
        Processes.run(List.of(tools.ffmpeg(),"-v","error","-f","lavfi","-i","testsrc2=s=640x360:r=30",
                "-f","lavfi","-i","sine=frequency=440:sample_rate=48000","-t","3","-c:v","libx264","-c:a","aac",source.toString()),25);
        var entry=Storage.inspect(source);
        media=List.of(entry);
        cut=Cut.start(Source.from(entry,MediaInfo.probe(tools,source)),30);
    }
    private static void await(java.util.function.BooleanSupplier done)throws Exception{
        for(int i=0;i<1500&&!done.getAsBoolean();i++)Thread.sleep(20);
        assertTrue(done.getAsBoolean());
    }
    @Test void compositePlaybackAndExport()throws Exception{
        var first=cut.parts().getFirst();
        var upper=first.range(0,SECOND).place(1,SECOND).adjust(Param.SCALE,50)
                .adjust(Param.ROTATE,1).adjust(Param.BRIGHTNESS,25).adjust(Param.FADE_IN,350);
        var audio=first.range(0,SECOND).place(2,SECOND).adjust(Param.VOLUME,30).adjust(Param.SPEED,50);
        cut=cut.split(0,SECOND).replace(-1,upper,audio);
        try(var player=new Monitor();var job=new MovieExport()){
            var error=new AtomicReference<String>();
            player.request(tools,media,cut,SECOND,320,false,error::set);
            await(()->!player.loading);
            assertNull(error.get());assertNotNull(player.frame);
            assertEquals(SECOND,player.frame.time());assertEquals(320,player.frame.image().getWidth());
            player.request(tools,media,cut,2*SECOND,320,true,error::set);
            await(()->!player.playing);
            assertNull(error.get());assertTrue(player.frame.time()>2*SECOND);
            var done=new AtomicReference<Path>();
            job.start(tools,media,cut,new MovieExport.Profile(640,360,30,2,128,false),root,"studio sample",done::set);
            await(()->!job.running);
            assertNotNull(done.get(),job.status);
            assertNotEquals(media.getFirst().path(),done.get());
            var info=MediaInfo.probe(tools,done.get());
            assertTrue(info.audio());assertEquals(3,info.duration(),.05);
            Processes.run(List.of(tools.ffmpeg(),"-v","error","-xerror","-i",done.get().toString(),"-f","null","-"),20);
        }
    }
    @Test void audioSeekAndMute()throws Exception{
        var paths=Projects.resolve(cut,media);
        var args=Composition.sound(tools,cut,paths,SECOND);
        var child=new ProcessBuilder(args).redirectError(ProcessBuilder.Redirect.INHERIT).start();
        try{
            byte[] bytes=child.getInputStream().readNBytes(500000);
            assertTrue(child.waitFor(10,java.util.concurrent.TimeUnit.SECONDS));
            assertEquals(0,child.exitValue());
            assertEquals(2*48000*4,bytes.length);
            int peak=0;
            for(int i=1;i<bytes.length;i+=2)peak=Math.max(peak,Math.abs((int)bytes[i]));
            assertTrue(peak>1);
        }finally{child.toHandle().destroyForcibly();}
        assertTrue(Composition.sound(tools,cut.track(0,new Track(false,false,true,false)),paths,0).isEmpty());
    }
    @Test void cancelWhileEncoding()throws Exception{
        try(var job=new MovieExport()){
            var done=new AtomicReference<Path>();
            job.start(tools,media,cut,new MovieExport.Profile(1920,1080,60,12,160,false),root,"cancel",done::set);
            await(()->job.status.startsWith("Encoding")||!job.running);
            Thread.sleep(90);
            job.cancel();await(()->!job.running);
            assertNull(done.get());assertEquals("Export cancelled",job.status);
            try(var files=Files.list(root)){assertEquals(1,files.count());}
        }
    }
}
