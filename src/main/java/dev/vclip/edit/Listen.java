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
    private final Thread worker;

    Listen(BatchStream stream,Consumer<String> warn){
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
                        out.write(block,0,size-size%4);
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
