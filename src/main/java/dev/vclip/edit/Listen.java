package dev.vclip.edit;

import java.io.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import javax.sound.sampled.*;

/** Small, local, opt-in PCM preview. The playback device becomes the clock while it is available. */
final class Listen implements AutoCloseable {
    private static final AudioFormat FORMAT=new AudioFormat(48000,16,2,true,false);
    private final CountDownLatch start=new CountDownLatch(1),ready=new CountDownLatch(1);
    private volatile SourceDataLine line;
    private final BatchStream stream;
    private volatile boolean stopped;
    private final TrackLevels levels;
    private volatile long played;
    float strip(int lane,boolean hold){
        return levels==null?0:levels.peak(lane,played,hold?18:3);
    }
    private volatile int peaks;
    private volatile long overload;
    int peak(boolean right){return right?peaks>>>16:peaks&65535;}
    boolean nearLimit(){return System.nanoTime()-overload<900_000_000L&&overload!=0;}
    private void measure(byte[] pcm,int size){
        int l=0,r=0;
        for(int i=0;i+3<size;i+=4){
            l=Math.max(l,Math.abs((pcm[i]&255)|(pcm[i+1]<<8)));
            r=Math.max(r,Math.abs((pcm[i+2]&255)|(pcm[i+3]<<8)));
        }
        peaks=(r<<16)|l;
        if(Math.max(l,r)>=32000)overload=System.nanoTime();
    }
    private final Thread worker;

    Listen(BatchStream stream,TrackLevels levels,Consumer<String> warn){
        this.levels=levels;
        if(levels!=null)stream.meter(levels);
        this.stream=stream;
        worker=Thread.ofPlatform().daemon().name("VClip preview audio").start(()->{
            try{
                try(var pipe=stream;SourceDataLine out=AudioSystem.getSourceDataLine(FORMAT)){
                    if(stopped)return;
                    out.open(FORMAT,19200);
                    byte[] block=new byte[3840];
                    int size=pipe.readNBytes(block,0,block.length);
                    if(size==0)throw new IOException("No audio samples");
                    line=out;ready.countDown();start.await();
                    if(stopped)return;
                    out.start();
                    do{
                        if(stopped)return;
                        measure(block,size);
                        out.write(block,0,size-size%4);
                        played=out.getLongFramePosition();
                    }while((size=pipe.readNBytes(block,0,block.length))>0);
                    if(!stopped)out.drain();
                }
            }catch(InterruptedException e){Thread.currentThread().interrupt();}
            catch(Exception e){if(!stopped)warn.accept("Preview audio unavailable · "+e.getMessage());}
            finally{
                line=null;
                ready.countDown();
                stream.close();
            }
        });
    }
    void begin()throws InterruptedException{
        if(!ready.await(4,TimeUnit.SECONDS))throw new IllegalStateException("Audio preview timed out");
        start.countDown();
    }
    long elapsed(long fallback){
        var out=line;
        return out!=null&&out.isOpen()?out.getLongFramePosition()*1_000_000_000L/48000:fallback;
    }
    @Override public void close(){
        stopped=true;
        worker.interrupt();
        start.countDown();
        stream.close();
    }
}
