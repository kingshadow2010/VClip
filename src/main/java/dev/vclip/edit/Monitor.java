package dev.vclip.edit;

import dev.vclip.encoder.*;
import dev.vclip.storage.Storage;
import java.awt.image.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import static dev.vclip.edit.Cut.SECOND;

/** Single decoder with bounded pending seeks. A new seek invalidates the running process. */
public final class Monitor implements AutoCloseable {
    public record Frame(BufferedImage image,long time){}
    private final ThreadPoolExecutor worker=new ThreadPoolExecutor(1,1,0,TimeUnit.SECONDS,new ArrayBlockingQueue<>(1),
            Thread.ofPlatform().daemon().name("VClip player").factory());
    private volatile Process active;
    private volatile long generation;
    private Tools checked;
    public volatile boolean sound;
    private volatile Listen listen;
    public volatile boolean playing,loading;
    public volatile Frame frame;

    public synchronized void stop(){
        generation++;
        worker.getQueue().clear();
        Process child=active;
        if(child!=null)child.toHandle().destroyForcibly();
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
                int fps=Math.min(30,cut.fps()),height=width*9/16;
                var paths=Projects.resolve(cut,media);
                var args=Composition.build(tools,cut,paths,width,height,fps,start,true,!play);
                var mix=sound&&play?Composition.sound(tools,cut,paths,start):List.<String>of();
                if(!play)Collections.addAll(args,"-frames:v","1");
                Collections.addAll(args,"-an","-pix_fmt","bgr24","-threads","1","-f","rawvideo","pipe:1");
                if(generation!=id)return;
                Process child=new ProcessBuilder(args).start();
                active=child;
                var errors=new Processes.Tail();
                Thread reader=Processes.drain(child.getErrorStream(),errors);
                try(var pipe=new DataInputStream(child.getInputStream());
                        var audio=mix.isEmpty()?null:new Listen(mix,message->{if(id==generation)failure.accept(message);})){
                    listen=audio;
                    if(generation!=id)return;
                    long clock=0;
                    for(int i=0;generation==id;i++){
                        var im=new BufferedImage(width,height,BufferedImage.TYPE_3BYTE_BGR);
                        byte[] pixels=((DataBufferByte)im.getRaster().getDataBuffer()).getData();
                        int n=pipe.readNBytes(pixels,0,pixels.length);
                        if(n==0&&i>0)break;
                        if(n!=pixels.length){reader.join(500);throw new IOException("Cannot decode preview · "+errors);}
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
                    if(generation==id&&(!child.waitFor(3,TimeUnit.SECONDS)||child.exitValue()!=0))
                        throw new IOException("Preview failed · "+errors);
                }finally{child.toHandle().destroyForcibly();active=null;listen=null;}
            }catch(InterruptedException e){Thread.currentThread().interrupt();}
            catch(Exception e){if(id==generation)failure.accept(Objects.toString(e.getMessage(),"Preview error"));}
            finally{synchronized(Monitor.this){if(id==generation){playing=false;loading=false;}}}
        });
    }
    public void close(){stop();worker.shutdownNow();}
}
