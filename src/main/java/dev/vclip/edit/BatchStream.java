package dev.vclip.edit;

import dev.vclip.encoder.Processes;
import dev.vclip.encoder.Tools;
import java.io.*;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.TimeUnit;

/** Pull-based raw frames or stereo PCM. The consumer provides the backpressure.
 * Only one FFmpeg child per stream. Aborting must never wait for a pipe lock. */
final class BatchStream extends InputStream {
    private final Tools tools;
    private final Cut cut;
    private final Map<Cut.Source,Path> paths;
    private final Iterator<Span> spans;
    private final int width,height,fps;
    private final boolean audio,single,display,background;
    private volatile boolean aborted;
    private volatile Process child;
    private long produced;
    private Processes.Tail tail;
    private Thread reader;
    private InputStream pipe;
    private long left;

    BatchStream(Tools tools,Cut cut,Map<Cut.Source,Path> paths,List<Span> spans,int w,int h,int fps,
                boolean audio,boolean single,boolean display,boolean background){
        this.tools=tools;this.cut=cut;this.paths=paths;this.spans=spans.iterator();
        width=w;height=h;this.fps=fps;this.audio=audio;this.single=single;
        this.display=display;this.background=background;
    }
    private IOException failure(String message){
        String reason=tail.toString();
        if(audio&&reason.contains("rubberband")&&reason.contains("No such filter"))
            return new IOException("Speed ramp audio needs FFmpeg with Rubber Band · change FFmpeg in Settings or mute the track");
        return new IOException(message+" · "+reason);
    }
    private boolean advance()throws IOException{
        if(child!=null){
            try{
                // A fractional sample can be rounded up by atrim. Never accumulate it.
                if(pipe.read()!=-1&&(!audio||pipe.readNBytes(4).length==4))
                    throw new IOException("Too much decoded data");
                if(!child.waitFor(5,TimeUnit.SECONDS)||child.exitValue()!=0){
                    reader.join(500);
                    throw failure("Batch decode failed");
                }
                pipe.close();
                child=null;
            }catch(InterruptedException ex){Thread.currentThread().interrupt();throw new InterruptedIOException();}
        }
        if(!spans.hasNext())return false;
        var span=spans.next();
        produced=0;
        left=audio?span.samples()*4:span.frames()*width*height*3/(display?1:2);
        if(aborted)throw new InterruptedIOException();
        var args=Composition.raw(tools,cut,paths,span,width,height,fps,audio,single,display);
        child=new ProcessBuilder(args).start();
        if(aborted){close();throw new InterruptedIOException();}
        JobPriority.background(child,background);
        tail=new Processes.Tail();
        reader=Processes.drain(child.getErrorStream(),tail);
        pipe=child.getInputStream();
        return true;
    }
    @Override public int read(byte[] b,int off,int len)throws IOException{
        Objects.checkFromIndexSize(off,len,b.length);
        if(len==0)return 0;
        if(aborted)throw new InterruptedIOException();
        while(left==0)if(!advance())return -1;
        int size=pipe.read(b,off,(int)Math.min(len,left));
        if(size<0){
            if(audio&&produced>0&&left<=4){
                size=(int)Math.min(left,len);
                Arrays.fill(b,off,off+size,(byte)0);
            }else{
                try{reader.join(500);}
                catch(InterruptedException ex){Thread.currentThread().interrupt();throw new InterruptedIOException();}
                throw failure("Incomplete batch · missing "+left+" bytes");
            }
        }
        produced+=size;left-=size;
        return size;
    }
    @Override public int read()throws IOException{
        var one=new byte[1];
        return read(one,0,1)<0?-1:one[0]&255;
    }
    @Override public void close(){
        aborted=true;
        Process p=child;
        if(p!=null&&p.isAlive())p.toHandle().destroyForcibly();
    }
}
