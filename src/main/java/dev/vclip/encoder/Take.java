package dev.vclip.encoder;

import dev.vclip.audio.AudioHistory;
import dev.vclip.buffer.ReplayRing.*;
import dev.vclip.config.Settings;
import dev.vclip.storage.*;
import java.io.*;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

/** Manual recording taps the same IDR stream as replay. Never wait for disk on either capture thread. */
public final class Take {
    private final ArrayBlockingQueue<Unit> queue=new ArrayBlockingQueue<>(240);
    private final AtomicLong queuedBytes=new AtomicLong();
    private final AtomicBoolean cancelled=new AtomicBoolean();
    private final VideoSession video;
    private final AudioHistory sound;
    private final Settings cfg;
    private final long floor;
    private volatile boolean stopped,overflow;
    private volatile long seconds;
    private static final byte[] EMPTY=new byte[0];

    public Take(VideoSession video,AudioHistory sound,Settings cfg,long startNs){
        this.video=video;this.sound=sound;this.cfg=cfg;
        floor=VideoSession.slot(startNs,video.origin(),cfg.fps);
    }
    public boolean stopping(){return stopped;}
    public long seconds(){return seconds;}
    public void stop(){stopped=true;}
    public void cancel(){cancelled.set(true);stop();}
    void offer(Unit unit){
        if(stopped||unit.index()<floor)return;
        if(queuedBytes.addAndGet(unit.bytes().length)>16L*1024*1024||!queue.offer(unit)){
            overflow=true;stopped=true;
        }
    }
    private void check()throws IOException{
        if(overflow)throw new IOException("Disk or muxer cannot keep up with capture");
        if(cancelled.get())throw new IOException("Recording cancelled");
    }
    public Storage.Entry finish(Path folder)throws Exception{
        Files.createDirectories(folder);
        Path work=Files.createTempDirectory(folder,".vclip-take-");
        try{return spool(folder,work);}
        finally{
            video.record(null);
            try(var files=Files.list(work)){
                for(var file:files.toList())Files.deleteIfExists(file);
            }catch(IOException failure){warn(failure);}
            try{Files.deleteIfExists(work);}catch(IOException failure){warn(failure);}
        }
    }
    private static void warn(IOException error){
        System.getLogger("VClip").log(System.Logger.Level.WARNING,"Manual recording cleanup",error);
    }
    /** One file handle per keyframe-aligned run. Close before FFmpeg opens it on Windows. */
    static final class RawRuns implements Closeable {
        private final Path path;
        private OutputStream stream;

        RawRuns(Path path) { this.path = path; }

        void append(byte[] picture) throws IOException {
            if (stream == null) {
                stream = new BufferedOutputStream(Files.newOutputStream(path, StandardOpenOption.CREATE_NEW), 65536);
            }
            stream.write(picture);
        }

        void seal() throws IOException {
            if (stream == null) throw new IOException("Recording run contains no pictures");
            close();
        }

        @Override public void close() throws IOException {
            if (stream != null) {
                OutputStream current = stream;
                stream = null;
                current.close();
            }
        }
    }

    private Storage.Entry spool(Path folder,Path work)throws Exception{
        Path raw=work.resolve("take.h264"),audio=work.resolve("mix.raw"),manifest=work.resolve("take.ffconcat");
        Path part=work.resolve("final.part");
        int fps=cfg.fps,number=0;
        long start=-1,end=0,audioAt=0,bytes=0;
        boolean audible=false;
        // Only metadata for the current run stays resident. Closed runs begin with an IDR.
        var stamps=new ArrayList<Unit>();
        try(var runs=new RawRuns(raw);
            var list=Files.newBufferedWriter(manifest);
            var pcm=new BufferedOutputStream(Files.newOutputStream(audio))){
            list.write("ffconcat version 1.0\n");
            while(true){
                check();
                Unit next=queue.poll(75,TimeUnit.MILLISECONDS);
                if(next!=null)queuedBytes.addAndGet(-next.bytes().length);
                if(next==null&&(!stopped||!queue.isEmpty()))continue;
                if(start<0){
                    if(next==null)throw new IOException("Stopped before first keyframe");
                    if(!next.key())continue;
                    start=audioAt=next.index();
                }
                long until=next==null?end:next.index();
                if(cfg.audioTracks()>0&&(until-audioAt>=fps||next==null)){
                    while(audioAt<until){
                        long limit=Math.min(until,audioAt+fps);
                        var slice=new Snapshot(List.of(new Unit(audioAt,true,EMPTY),new Unit(limit-1,false,EMPTY)),0,fps,video.origin());
                        byte[] samples=sound.mix(slice);
                        if(samples.length>0)audible=true;
                        pcm.write(samples.length==0?new byte[slice.frames()*(48000/fps)*2]:samples);
                        audioAt=limit;
                    }
                }
                if(next==null||next.key()&&!stamps.isEmpty()&&until-stamps.getFirst().index()>=12L*fps){
                    Path file=work.resolve("run"+number+++".mp4");
                    var span=new Snapshot(stamps,0,fps,video.origin());
                    runs.seal();
                    Muxer.remux(video.tools,span,raw,audio,false,work.resolve("time.txt"),file,cancelled);
                    list.write("file "+file.getFileName()+"\nduration "+((until-stamps.getFirst().index())/(double)fps)+"\n");
                    stamps.clear();Files.delete(raw);
                    if(next==null)break;
                }
                if(stamps.isEmpty()&&Files.getFileStore(work).getUsableSpace()<bytes+32L*1024*1024)
                    throw new IOException("Not enough free space to finalize recording");
                runs.append(next.bytes());
                bytes+=next.bytes().length;
                stamps.add(new Unit(next.index(),next.key(),EMPTY));
                end=next.index()+1;seconds=(end-start)/fps;
            }
        }
        check();
        var args=new ArrayList<>(List.of(video.tools.ffmpeg(),"-nostdin","-v","error","-xerror","-n",
            "-f","concat","-safe","1","-i",manifest.toString()));
        if(audible)Collections.addAll(args,"-f","s16le","-ar","48000","-ac","1","-i",audio.toString(),"-c:a","aac","-b:a","128k");
        Collections.addAll(args,"-c:v","copy","-movflags","+faststart","-f","mp4",part.toString());
        Processes.run(args,Math.toIntExact(Math.min(Integer.MAX_VALUE,120+seconds)),cancelled);
        var info=MediaInfo.probe(video.tools,part);
        if(!info.codec().equals("h264")||info.width()!=cfg.width()||info.height()!=cfg.height()
                ||info.audio()!=audible||Math.abs(info.duration()-(end-start)/(double)fps)>.05)
            throw new IOException("Manual recording stream verification failed: "+info);
        check();
        return Storage.publish(part,cfg,folder,LocalDateTime.now(),Storage.Origin.MANUAL);
    }
}
