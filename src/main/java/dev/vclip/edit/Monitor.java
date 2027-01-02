package dev.vclip.edit;

import dev.vclip.encoder.*;
import dev.vclip.storage.Storage;
import java.awt.image.*;
import java.io.*;
import java.nio.file.*;
import dev.vclip.storage.MediaInfo;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import static dev.vclip.edit.Cut.SECOND;

/** Single decoder with bounded pending seeks. A new seek invalidates the running process. */
public final class Monitor implements AutoCloseable {
    public record Frame(BufferedImage image,long time){}
    private final ThreadPoolExecutor worker=new ThreadPoolExecutor(1,1,0,TimeUnit.SECONDS,new ArrayBlockingQueue<>(1),
            Thread.ofPlatform().daemon().name("VClip player").factory());
    private final dev.vclip.config.Settings prefs;
    public Monitor(){this(new dev.vclip.config.Settings());}
    Monitor(dev.vclip.config.Settings prefs){this.prefs=prefs;}
    private volatile Process active;
    private volatile long generation;
    private Tools checked;
    public volatile boolean sound;
    private volatile Listen listen;
    public int peak(boolean right){Listen live=listen;return playing&&live!=null?live.peak(right):0;}
    public float strip(int lane,boolean hold){
        Listen live=listen;
        return playing&&live!=null?live.strip(lane,hold):0;
    }
    public boolean nearLimit(){Listen live=listen;return playing&&live!=null&&live.nearLimit();}
    private volatile BatchStream frames;
    public volatile boolean playing,loading;
    public volatile Frame frame;
    private Frame reading;

    /** Single render consumer. Pixels remain stable until its next acquisition. */
    public synchronized Frame acquireFrame(){
        return reading=frame;
    }

    // A decoder can run ahead while one buffer is displayed and another awaits display.
    private synchronized int writableSlot(BufferedImage[] buffers){
        var published=frame;
        for(int i=0;i<buffers.length;i++){
            var image=buffers[i];
            if(image==null||((reading==null||reading.image()!=image)
                    &&(published==null||published.image()!=image)))return i;
        }
        throw new IllegalStateException("No writable preview buffer");
    }

    BufferedImage nextImage(BufferedImage[] buffers,int width,int height){
        int index=writableSlot(buffers);
        if(buffers[index]==null)
            buffers[index]=new BufferedImage(width,height,BufferedImage.TYPE_3BYTE_BGR);
        return buffers[index];
    }

    // Access the temporary file only on the decoder worker. Original audio and exports
    // always resolve from library entries, even when the monitor uses a proxy.
    private Path proxy;
    public volatile Cut.Source cached;
    public volatile boolean building;
    public volatile boolean useProxy=true;
    private void discard()throws IOException{
        if(proxy!=null)Files.deleteIfExists(proxy);
        proxy=null;cached=null;
    }
    public synchronized void prepare(Tools tools,List<Storage.Entry> media,Cut.Source source,int width,Consumer<String> message){
        if(width!=320&&width!=640&&width!=960)throw new IllegalArgumentException("Unsupported proxy width");
        stop();
        long id=generation;
        building=true;
        worker.execute(()->{
            Path temp=null;
            try{
                var path=Projects.resolve(Cut.start(source,30),media).get(source);
                if(dev.vclip.storage.Catalog.still(path))throw new IOException("Choose a video");
                discard();
                temp=Files.createTempFile("vclip-preview-", ".mp4");
                if(id!=generation)return;
                var proc=JobPriority.start(new ProcessBuilder(tools.ffmpeg(),"-nostdin","-v","error","-xerror","-protocol_whitelist","file",
                    "-threads","1","-f","mov","-i",path.toString(),"-map","0:v:0","-an","-vf",
                    "scale="+width+":"+width*9/16+":force_original_aspect_ratio=decrease:force_divisible_by=2,setsar=1",
                    "-fps_mode","passthrough","-c:v","libx264","-g","15","-preset","veryfast","-threads","1",
                    "-crf",""+prefs.proxyCrf,"-fs",prefs.proxyMiB+"Mi","-y",temp.toString()), prefs.editorBackground);
                active=proc;
                try{
                    var error=new Processes.Tail();
                    var log=Processes.drain(proc.getErrorStream(),error);
                    if(id!=generation)return;
                    if(!proc.waitFor(30,TimeUnit.MINUTES))throw new IOException("Proxy timed out");
                    log.join(300);
                    if(proc.exitValue()!=0)throw new IOException(error.toString());
                }finally{
                    proc.toHandle().destroyForcibly();
                    proc.waitFor(2,TimeUnit.SECONDS);
                    active=null;
                }
                if(id!=generation)return;
                var info=MediaInfo.probe(tools,temp);
                if(!Double.isFinite(info.duration())||Math.abs(info.duration()-source.duration()/(double)SECOND)>.1||
                   Files.size(temp)>=prefs.proxyMiB*1024L*1024)throw new IOException("Incomplete proxy or "+prefs.proxyMiB+" MiB limit reached");
                synchronized(this){
                    if(id!=generation)return;
                    proxy=temp;temp=null;cached=source;useProxy=true;
                    message.accept("Proxy ready · "+info.width()+" × "+info.height());
                }
            }catch(Exception ex){
                if(id==generation)message.accept("Proxy failed · "+ex.getMessage());
            }finally{
                if(temp!=null)try{Files.deleteIfExists(temp);}catch(IOException ex){warn(ex);}
                synchronized(this){if(id==generation)building=false;}
            }
        });
    }
    private static void warn(IOException ex){
        System.getLogger("VClip").log(System.Logger.Level.WARNING,"Cannot remove temporary proxy",ex);
    }
    public synchronized void stop(){
        building=false;
        generation++;
        worker.getQueue().clear();
        Process child=active;
        if(child!=null)child.toHandle().destroyForcibly();
        var stream=frames;
        if(stream!=null)stream.close();
        Listen monitor=listen;
        if(monitor!=null)monitor.close();
        playing=false;loading=false;
    }
    public synchronized void request(Tools tools,List<Storage.Entry> media,Cut cut,long time,int width,boolean play,Consumer<String> failure){
        stop();
        if(cut.duration()==0){frame=null;return;}
        long start=Math.clamp(time,0,cut.duration()-1);
        long id=generation;
        loading=true;playing=play;
        worker.execute(()->{
            try{
                if(!tools.equals(checked)){Composition.check(tools);checked=tools;}
                double scale=width/(double)Math.max(cut.output().width(),cut.output().height());
                int fps=Math.min(prefs.previewRate,cut.fps()),height=Math.max(2,(int)Math.round(cut.output().height()*scale/2)*2);
                int pixelsWide=Math.max(2,(int)Math.round(cut.output().width()*scale/2)*2);
                if(generation!=id)return;
                var paths=Projects.resolve(cut,media,play?-1:start,()->generation!=id);
                if(generation!=id)return;
                var video=new HashMap<>(paths);
                if(useProxy&&cached!=null&&video.containsKey(cached))video.put(cached,proxy);
                var spans=Span.plan(cut,start,fps,prefs.editorInputs,!play,pixelsWide,height);
                if(generation!=id)return;
                boolean audible=sound&&play&&Composition.audible(cut);
                var meters=audible&&TrackLevels.supported(tools.ffmpeg())?new TrackLevels(cut.tracks().size(),start):null;
                try(var pipe=new BatchStream(tools,cut,video,spans,pixelsWide,height,fps,false,!play,true,false);
                    var audio=!audible?null:new Listen(new BatchStream(tools,cut,paths,spans,0,0,fps,true,false,true,false),meters,
                            message->{if(id==generation)failure.accept(message);})){
                    frames=pipe;
                    listen=audio;
                    if(generation!=id)return;
                    long clock=0;
                    var buffers=new BufferedImage[3];
                    for(int i=0;generation==id;i++){
                        var im=nextImage(buffers,pixelsWide,height);
                        byte[] pixels=((DataBufferByte)im.getRaster().getDataBuffer()).getData();
                        int n=pipe.readNBytes(pixels,0,pixels.length);
                        if(n==0&&i>0)break;
                        if(n!=pixels.length)throw new IOException("Cannot decode preview");
                        if(i==0){
                            if(audio!=null)audio.begin();
                            clock=System.nanoTime();
                        }
                        long due=i*1_000_000_000L/fps;
                        while(id==generation){
                            long elapsed=System.nanoTime()-clock;
                            long wait=due-(audio==null?elapsed:audio.elapsed(elapsed));
                            if(wait<=0)break;
                            if(elapsed-due>3_000_000_000L)throw new IOException("Preview audio stalled");
                            TimeUnit.NANOSECONDS.sleep(Math.min(wait,20_000_000L));
                        }
                        synchronized(Monitor.this){
                            if(generation!=id)return;
                            frame=new Frame(im,start+i*SECOND/fps);
                            loading=false;
                        }
                    }
                }finally{frames=null;listen=null;}
            }catch(InterruptedException e){Thread.currentThread().interrupt();}
            catch(Exception e){if(id==generation)failure.accept(Objects.toString(e.getMessage(),"Preview error"));}
            finally{synchronized(Monitor.this){if(id==generation){playing=false;loading=false;}}}
        });
    }
    public synchronized void close(){
        if(worker.isShutdown())return;
        stop();
        worker.execute(()->{try{discard();}catch(IOException ex){warn(ex);}});
        worker.shutdown();
    }
}
