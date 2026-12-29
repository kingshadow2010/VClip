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
    private final ExportMemory memory;
    public MovieExport(){this(new Settings());}
    MovieExport(Settings prefs){this(prefs,new ExportMemory());}
    MovieExport(Settings prefs,ExportMemory memory){this.prefs=prefs;this.memory=memory;}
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

    public enum State { Pending,Running,Completed,Failed,Cancelled }
    public record Item(long id,String name,State state,String detail){}
    private record Request(long id,Tools tools,List<Storage.Entry> media,Cut cut,Profile profile,
                           Path folder,String name,Consumer<Path> done){}
    private record Archive(Request request,Item result){}
    // Jobs own immutable edit snapshots. One active graph per editor, with bounded retry history.
    private final ArrayDeque<Request> pending=new ArrayDeque<>();
    private final ArrayDeque<Archive> history=new ArrayDeque<>();
    private Request current;
    private long serial;
    private boolean closed;

    public synchronized List<Item> items(){
        var items=new ArrayList<Item>();
        if(current!=null)items.add(new Item(current.id,current.name,State.Running,status+remaining()));
        for(var r:pending)items.add(new Item(r.id,r.name,State.Pending,r.profile.height+"p"));
        for(var entry:history)items.add(entry.result);
        return List.copyOf(items);
    }
    public synchronized boolean first(long id){
        for(var r:pending)if(r.id==id){
            pending.remove(r);pending.addFirst(r);return true;
        }
        return false;
    }
    private void archive(Request r,State state,String detail){
        history.addFirst(new Archive(r,new Item(r.id,r.name,state,detail)));
        while(history.size()>8)history.removeLast();
    }
    public synchronized boolean cancel(long id){
        if(current!=null&&current.id==id){cancel();return true;}
        for(var r:pending)if(r.id==id){
            pending.remove(r);archive(r,State.Cancelled,"Removed from queue");return true;
        }
        return false;
    }
    public synchronized boolean retry(long id){
        for(var a:history)if(a.result.id==id){
            var r=a.request;
            start(r.tools,r.media,r.cut,r.profile,r.folder,r.name,r.done);
            return true;
        }
        return false;
    }
    public synchronized void start(Tools tools,List<Storage.Entry> media,Cut cut,Profile profile,Path folder,String name,Consumer<Path> done){
        if(closed)throw new IllegalStateException("Export queue closed");
        if(pending.size()>=8)throw new IllegalStateException("Eight exports waiting · finish or remove a job");
        var r=new Request(++serial,tools,List.copyOf(media),cut,profile,folder,name,done);
        if(current==null)dispatch(r);
        else pending.addLast(r);
    }
    private void dispatch(Request r){
        current=r;cancelled.set(false);progress=0;running=true;status="Checking footage…";
        job=Thread.ofPlatform().daemon().name("VClip movie export").start(()->{
            State state=State.Failed;
            try{
                Path out=render(r.tools,r.media,r.cut,r.profile,r.folder,r.name);
                progress=1;status="Saved · "+out.getFileName();state=State.Completed;
                try{r.done.accept(out);}
                catch(RuntimeException callback){
                    System.getLogger("VClip").log(System.Logger.Level.WARNING,"Export notification failed",callback);
                }
            }catch(Exception e){
                if(cancelled.get()){status="Export cancelled";state=State.Cancelled;}
                else{
                    status="Export error · "+Objects.toString(e.getMessage(),e.getClass().getSimpleName());
                    System.getLogger("VClip").log(System.Logger.Level.WARNING,status,e);
                }
            }finally{
                synchronized(this){
                    archive(r,state,status);
                    current=null;job=null;
                    if(!closed&&!pending.isEmpty())dispatch(pending.removeFirst());
                    else running=false;
                }
            }
        });
    }
    private void check()throws InterruptedException{
        if(cancelled.get()||Thread.interrupted())throw new InterruptedException();
    }
    private Path render(Tools tools,List<Storage.Entry> media,Cut cut,Profile p,Path folder,String name)throws Exception{
        check();
        memory.before(p);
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
        try(var output=new ExportFile(folder);
            var plan=new Delivery(tools,cut,p,paths,prefs.editorInputs,prefs.editorBackground)){
            Path temp=output.path;
            delivery=plan;
            check();
            status="Preparing audio…";
            plan.mix(folder);
            try{encode(plan,temp,cut,p,encoder,false);}
            catch(IOException failure){
                check();
                // Never start another writer on the same path if teardown failed.
                if(failure instanceof ExportMemory.Pressure || failure instanceof ExportFile.StopFailure ||
                        failure.getSuppressed().length!=0)throw failure;
                boolean lowMemory=allocationFailure(encoder,failure);
                if(encoder.equals(p.codec.encoder)&&!lowMemory)throw failure;
                plan.finish();
                String reason=lowMemory?"x264 allocation failed. Retrying with shorter lookahead":
                        "Hardware encoder failed. Retrying in software";
                System.getLogger("VClip").log(System.Logger.Level.WARNING,reason,failure);
                progress=0;
                try{encode(plan,temp,cut,p,"libx264",lowMemory);}
                catch(Exception retry){retry.addSuppressed(failure);throw retry;}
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
        }finally{delivery=null;}
    }
    static boolean allocationFailure(String encoder,IOException error){
        String detail=Objects.toString(error.getMessage(),"").toLowerCase(Locale.ROOT);
        return encoder.equals("libx264")&&detail.contains("x264")&&
                (detail.contains("malloc of size")||detail.contains("cannot allocate memory"));
    }
    private void encode(Delivery plan,Path temp,Cut cut,Profile p,String encoder,boolean lowMemory)throws Exception{
        check();
        memory.before(p);
        started=System.nanoTime();
        status=lowMemory?"Retry · x264 short lookahead":"Encoding · "+encoder;
        var args=new ArrayList<>(plan.graph);
        boolean cpu=encoder.equals(p.codec.encoder);
        Collections.addAll(args,"-c:v",encoder,"-pix_fmt",cpu?"yuv420p":"nv12","-b:v",p.megabits+"M");
        if(cpu){
            Collections.addAll(args,"-threads",""+prefs.editorThreads);
            switch(p.codec){
                case H264->{
                    Collections.addAll(args,"-preset","veryfast");
                    // Keep resolution, rate, bitrate and the requested preset. Shrink only
                    // the number of future frames resident after an allocation failure.
                    if(lowMemory)Collections.addAll(args,"-x264-params","rc-lookahead=4:sync-lookahead=0");
                }
                case HEVC->Collections.addAll(args,"-preset","veryfast","-x265-params","pools=none:frame-threads="+prefs.editorThreads,"-tag:v","hvc1");
                case AV1->Collections.addAll(args,"-cpu-used","8","-row-mt","1");
            }
        }
        Collections.addAll(args,"-c:a","aac","-b:a",p.audioK+"k","-movflags","+faststart","-progress","pipe:1",
                "-nostats","-y","-f","mp4",temp.toAbsolutePath().toString());
        Process child=new ProcessBuilder(args).start();
        active=child;
        try(var guard=new ExportFile.Writer(child)){
            monitor(plan,cut,child);
        }finally{
            active=null;
        }
    }
    private void monitor(Delivery plan,Cut cut,Process child)throws Exception{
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
        plan.feed(child);
        while(!child.waitFor(250,TimeUnit.MILLISECONDS)){
            check();
            memory.during();
            if(System.nanoTime()-last.get()>120_000_000_000L)throw new IOException("Encoder stalled");
        }
        log.join(1200);reader.join(1200);check();
        plan.finish();
        if(child.exitValue()!=0)throw new IOException("FFmpeg failed · "+errors);
    }
    public synchronized void cancel(){
        cancelled.set(true);
        var plan=delivery;
        if(plan!=null)plan.abort();
        Process child=active;
        if(child!=null)child.toHandle().destroyForcibly();
        else if(job!=null)job.interrupt();
    }
    public synchronized void close(){
        closed=true;
        while(!pending.isEmpty())archive(pending.removeFirst(),State.Cancelled,"Editor closed");
        if(running)cancel();
    }
}
