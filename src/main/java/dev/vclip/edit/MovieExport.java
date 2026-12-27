package dev.vclip.edit;

import dev.vclip.config.Settings;
import dev.vclip.encoder.*;
import dev.vclip.media.Pictures;
import dev.vclip.storage.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.function.Consumer;

public final class MovieExport implements AutoCloseable {
    public enum Codec {
        H264("h264","libx264"), HEVC("hevc","libx265"), AV1("av1","libaom-av1");
        final String stream,encoder;
        Codec(String stream,String encoder){this.stream=stream;this.encoder=encoder;}
    }
    public record Profile(int width,int height,int fps,int megabits,int audioK,boolean hardware,Codec codec){
        public Profile(int width,int height,int fps,int megabits,int audioK,boolean hardware){
            this(width,height,fps,megabits,audioK,hardware,Codec.H264);
        }
        public Profile{
            if(width<160||height<90||width>3840||height>2160||width%2!=0||height%2!=0||
                codec==null||fps<1||fps>120||megabits<1||megabits>100||audioK<64||audioK>320)
                throw new IllegalArgumentException("Invalid export settings");
        }
    }
    private final Settings prefs;
    public MovieExport(){this(new Settings());}
    MovieExport(Settings prefs){this.prefs=prefs;}
    private final AtomicBoolean cancelled=new AtomicBoolean();
    private volatile Process active;
    private volatile Delivery delivery;
    public volatile double progress;
    private volatile long started;
    public String remaining(){
        double done=progress, elapsed=(System.nanoTime()-started)/1e9;
        if(!running||done<.02||elapsed<2||done>=.99)return "";
        long seconds=Math.round(elapsed*(1-done)/done);
        return String.format(Locale.ROOT,"   ·   about %d:%02d left",seconds/60,seconds%60);
    }
    public volatile String status="";
    public volatile boolean running;
    private Thread job;

    public void start(Tools tools,List<Storage.Entry> media,Cut cut,Profile profile,Path folder,String name,Consumer<Path> done){
        if(running)throw new IllegalStateException("Already exporting");
        cancelled.set(false);progress=0;running=true;status="Checking footage…";
        job=Thread.ofPlatform().daemon().name("VClip movie export").start(()->{
            try{
                Path out=render(tools,media,cut,profile,folder,name);
                progress=1;status="Saved · "+out.getFileName();done.accept(out);
            }catch(Exception e){
                if(cancelled.get())status="Export cancelled";
                else{
                    status="Export error · "+Objects.toString(e.getMessage(),e.getClass().getSimpleName());
                    System.getLogger("VClip").log(System.Logger.Level.WARNING,status,e);
                }
            }finally{running=false;}
        });
    }
    private void check()throws InterruptedException{
        if(cancelled.get()||Thread.interrupted())throw new InterruptedException();
    }
    private Path render(Tools tools,List<Storage.Entry> media,Cut cut,Profile p,Path folder,String name)throws Exception{
        check();
        Composition.check(tools);
        var paths=Projects.resolve(cut,media);
        for(var source:paths.keySet()){
            check();
            var path=paths.get(source);
            if(Catalog.still(path))continue;
            if(!Cut.Source.from(Storage.inspect(path),MediaInfo.probe(tools,path)).equals(source))
                throw new IOException("Source mismatch · "+path.getFileName());
        }
        var cfg=new Settings();
        cfg.resolution="custom";cfg.customWidth=p.width;cfg.customHeight=p.height;cfg.fps=p.fps;
        String encoder=p.codec!=Codec.H264?p.codec.encoder:tools.select(cfg,!p.hardware||!prefs.editorHardware,s->System.getLogger("VClip").log(System.Logger.Level.INFO,s));
        Files.createDirectories(folder);
        Path temp=Files.createTempFile(folder,".movie-",".part");
        try(var plan=new Delivery(tools,cut,p,paths,prefs.editorInputs,prefs.editorBackground)){
            delivery=plan;
            check();
            status="Preparing audio…";
            plan.mix(folder);
            try{encode(plan,temp,cut,p,encoder);}
            catch(IOException failure){
                check();
                if(encoder.equals(p.codec.encoder))throw failure;
                plan.finish();
                System.getLogger("VClip").log(System.Logger.Level.WARNING,"Retrying export in software",failure);
                progress=0;encode(plan,temp,cut,p,"libx264");
            }
            check();
            var info=MediaInfo.probe(tools,temp);
            if(!p.codec.stream.equals(info.codec())||info.width()!=p.width||info.height()!=p.height||
               plan.audible!=info.audio()||!Double.isFinite(info.duration())||
               Math.abs(info.duration()-cut.duration()/(double)Cut.SECOND)>Math.max(.1,2./p.fps))
                throw new IOException("Unexpected export streams or duration");
            Projects.resolve(cut,media);
            check();
            return Pictures.publish(temp,name,".mp4");
        }finally{delivery=null;Files.deleteIfExists(temp);}
    }
    private void encode(Delivery plan,Path temp,Cut cut,Profile p,String encoder)throws Exception{
        check();
        started=System.nanoTime();status="Encoding · "+encoder;
        var args=new ArrayList<>(plan.graph);
        boolean cpu=encoder.equals(p.codec.encoder);
        Collections.addAll(args,"-c:v",encoder,"-pix_fmt",cpu?"yuv420p":"nv12","-b:v",p.megabits+"M");
        if(cpu){
            Collections.addAll(args,"-threads",""+prefs.editorThreads);
            switch(p.codec){
                case H264->Collections.addAll(args,"-preset","veryfast");
                case HEVC->Collections.addAll(args,"-preset","veryfast","-x265-params","pools=none:frame-threads="+prefs.editorThreads,"-tag:v","hvc1");
                case AV1->Collections.addAll(args,"-cpu-used","8","-row-mt","1");
            }
        }
        Collections.addAll(args,"-c:a","aac","-b:a",p.audioK+"k","-movflags","+faststart","-progress","pipe:1",
                "-nostats","-y","-f","mp4",temp.toAbsolutePath().toString());
        Process child=new ProcessBuilder(args).start();
        active=child;
        JobPriority.background(child,prefs.editorBackground);
        var errors=new Processes.Tail();
        Thread log=Processes.drain(child.getErrorStream(),errors);
        AtomicLong last=new AtomicLong(System.nanoTime());
        Thread reader=Thread.ofPlatform().daemon().name("VClip export progress").start(()->{
            try(var stream=child.inputReader()){
                String s;
                while((s=stream.readLine())!=null)if(s.startsWith("out_time_us=")&&s.substring(12).matches("[0-9]+")){
                    double position=Long.parseLong(s.substring(12))/1e6*Cut.SECOND/cut.duration();
                    if(position>progress){last.set(System.nanoTime());progress=Math.min(.99,position);}
                }
            }catch(IOException e){System.getLogger("VClip").log(System.Logger.Level.DEBUG,"Progress stream ended",e);}
        });
        try{
            plan.feed(child);
            while(!child.waitFor(250,TimeUnit.MILLISECONDS)){
                check();
                if(System.nanoTime()-last.get()>120_000_000_000L)throw new IOException("Encoder stalled");
            }
            log.join(1200);reader.join(1200);check();
            plan.finish();
            if(child.exitValue()!=0)throw new IOException("FFmpeg failed · "+errors);
        }finally{
            active=null;
            if(child.isAlive()){
                child.toHandle().destroyForcibly();
                child.waitFor(3,TimeUnit.SECONDS);
            }
        }
    }
    public void cancel(){
        cancelled.set(true);
        var plan=delivery;
        if(plan!=null)plan.abort();
        Process child=active;
        if(child!=null)child.toHandle().destroyForcibly();
        else if(job!=null)job.interrupt();
    }
    public void close(){if(running)cancel();}
}
