package dev.vclip.edit;

import dev.vclip.encoder.Tools;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import static dev.vclip.edit.MovieExport.Profile;

/** Single pass for short sequences. Larger jobs spool only PCM and stream
 * YUV into one continuous encoder, keeping timestamps and codec state intact. */
final class Delivery implements AutoCloseable {
    final List<String> graph;
    final boolean audible;
    private final Tools tools;
    private final Cut cut;
    private final Profile output;
    private final Map<Cut.Source,Path> sources;
    private final List<Span> spans;
    private final boolean background,direct;
    private final AtomicReference<IOException> error=new AtomicReference<>();
    private volatile BatchStream current;
    private volatile boolean stopped;
    private Path pcm;
    private Thread feeder;

    Delivery(Tools tools,Cut cut,Profile p,Map<Cut.Source,Path> sources,int inputs,boolean background){
        this.tools=tools;this.cut=cut;this.output=p;this.sources=sources;this.background=background;
        spans=Span.plan(cut,0,p.fps(),inputs,false,p.width(),p.height());
        audible=Composition.audible(cut);
        if(!audible&&cut.parts().stream().noneMatch(part->Cut.video(part.lane())&&!cut.tracks().get(part.lane()).hidden()))
            throw new IllegalArgumentException("Enable a video or audio track");
        direct=spans.size()==1&&cut.parts().stream().noneMatch(part->part.source().title()!=null);
        if(direct){
            graph=Composition.build(tools,cut,sources,p.width(),p.height(),p.fps(),0,false,false);
        }else{
            graph=new ArrayList<>(List.of(tools.ffmpeg(),"-nostdin","-v","error","-xerror",
                    "-f","rawvideo","-pixel_format","yuv420p","-video_size",p.width()+"x"+p.height(),
                    "-framerate",""+p.fps(),"-i","pipe:0"));
        }
    }
    private BatchStream stream(boolean audio)throws IOException{
        var stream=new BatchStream(tools,cut,sources,spans,output.width(),output.height(),output.fps(),
                audio,false,false,background);
        current=stream;
        if(stopped){stream.close();throw new InterruptedIOException();}
        return stream;
    }
    void mix(Path folder)throws IOException{
        if(direct||!audible)return;
        pcm=Files.createTempFile(folder,".studio-", ".pcm");
        try(var audio=stream(true);var file=Files.newOutputStream(pcm)){
            audio.transferTo(file);
        }finally{current=null;}
        Collections.addAll(graph,"-f","s16le","-ar","48000","-ac","2","-i",pcm.toAbsolutePath().toString());
    }
    void feed(Process encoder){
        if(direct)return;
        error.set(null);
        feeder=Thread.ofPlatform().daemon().name("VClip video batches").start(()->{
            try(var video=stream(false);var pipe=encoder.getOutputStream()){
                video.transferTo(pipe);
            }catch(Exception e){
                error.set(e instanceof IOException io?io:new IOException(e));
                encoder.toHandle().destroyForcibly();
            }finally{current=null;}
        });
    }
    void finish()throws IOException,InterruptedException{
        if(feeder==null)return;
        feeder.join(1000);
        if(feeder.isAlive()){
            var stream=current;
            if(stream!=null)stream.close();
            feeder.join(2000);
            if(feeder.isAlive())abort();
            throw new IOException("Video feeder did not finish");
        }
        feeder=null;
        if(error.get()!=null)throw error.get();
    }
    void abort(){
        stopped=true;
        var batch=current;
        if(batch!=null)batch.close();
    }
    public void close()throws IOException{
        abort();
        if(pcm!=null)Files.deleteIfExists(pcm);
    }
}
