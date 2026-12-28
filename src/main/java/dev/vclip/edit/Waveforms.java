package dev.vclip.edit;

import dev.vclip.encoder.Tools;
import dev.vclip.storage.Storage;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

/** Source peaks, before mixer gain or effects. One local decode at a time, shared across trims. */
public final class Waveforms implements AutoCloseable {
    private static final int RATE=50;
    public record Envelope(byte[] peaks,String failure) {
        public int peak(long from,long to){
            int first=Math.clamp(from*RATE/Cut.SECOND,0,peaks.length);
            int last=Math.clamp(Math.ceilDiv(to*RATE,Cut.SECOND),first,peaks.length);
            int max=0;
            for(int i=first;i<last;i++)max=Math.max(max,peaks[i]&255);
            return max;
        }
    }
    private final Map<Cut.Source,Envelope> cache=new LinkedHashMap<>(24,.75f,true){
        @Override protected boolean removeEldestEntry(Map.Entry<Cut.Source,Envelope> e){return size()>16;}
    };
    private final Set<Cut.Source> pending=new HashSet<>();
    private final ExecutorService worker=Executors.newSingleThreadExecutor(
            Thread.ofPlatform().daemon().name("VClip source peaks").factory());
    private volatile Process active;
    private volatile boolean closed;
    public volatile long revision;
    public synchronized Envelope request(Tools tools,List<Storage.Entry> entries,Cut.Source source,boolean background){
        var ready=cache.get(source);
        if(ready!=null||closed||!source.audio()||pending.size()>=12||!pending.add(source))return ready;
        worker.execute(()->{
            Envelope result;
            try{
                var path=Projects.resolve(Cut.start(source,30),entries).get(source);
                if(closed)return;
                var p=new ProcessBuilder(tools.ffmpeg(),"-nostdin","-v","error","-xerror","-protocol_whitelist","file",
                        "-threads","1","-f",SoundFiles.demux(path),"-i",path.toString(),"-map","0:a:0","-vn","-ac","2","-ar","48000",
                        "-t",Double.toString(source.duration()/(double)Cut.SECOND),"-f","s16le","pipe:1")
                        .redirectError(ProcessBuilder.Redirect.DISCARD).start();
                active=p;
                if(closed)return;
                JobPriority.background(p,background);
                p.onExit().orTimeout(120,TimeUnit.SECONDS).exceptionally(timeout->{p.toHandle().destroyForcibly();return null;});
                try(var input=p.getInputStream()){
                    result=decode(input,source.duration());
                }
                if(p.waitFor()!=0)throw new IOException("Audio decode failed");
            }catch(Exception ex){
                if(closed)return;
                System.getLogger("VClip").log(System.Logger.Level.WARNING,"Cannot read waveform",ex);
                result=new Envelope(new byte[0],"Waveform unavailable · "+ex.getMessage());
            }finally{
                var p=active;
                if(p!=null&&p.isAlive())p.toHandle().destroyForcibly();
                active=null;
            }
            synchronized(this){
                pending.remove(source);
                if(!closed){cache.put(source,result);revision++;}
            }
        });
        return null;
    }
    static Envelope decode(InputStream pcm,long duration)throws IOException{
        var peaks=new byte[(int)Math.ceilDiv(duration*RATE,Cut.SECOND)];
        byte[] block=new byte[4*48000/RATE];
        int index=0,count;
        while((count=pcm.readNBytes(block,0,block.length))>0){
            if(count%4!=0)throw new IOException("Truncated stereo sample");
            int max=0;
            for(int i=0;i<count;i+=2)max=Math.max(max,Math.abs((block[i+1]<<8)|(block[i]&255)));
            if(index<peaks.length)peaks[index++]=(byte)Math.min(255,max>>7);
        }
        if(index==0)throw new IOException("No audio samples");
        return new Envelope(peaks,null);
    }
    @Override public synchronized void close(){
        closed=true;
        var p=active;
        if(p!=null)p.toHandle().destroyForcibly();
        worker.shutdownNow();
        pending.clear();cache.clear();
    }
}
