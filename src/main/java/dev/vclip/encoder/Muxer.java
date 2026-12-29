package dev.vclip.encoder;

import dev.vclip.buffer.ReplayRing.Snapshot;
import dev.vclip.config.Settings;
import dev.vclip.storage.*;
import java.io.*;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

public final class Muxer {
    private Muxer() {}

    // Piecewise offsets keep regular spans compact. A balanced tree bounds expression
    // depth even for a long clip with irregular delivery. N is the packet number.
    private static String offset(Snapshot clip, List<Integer> changes, int lo, int hi) {
        if (hi-lo==1) {
            int i=changes.get(lo);
            var units=clip.units();
            long base=units.get(i).index()-i-units.get(clip.trim()).index();
            int end=hi==changes.size()?units.size():changes.get(hi);
            if(end-i<2)return Long.toString(base);
            long slope=units.get(i+1).index()-units.get(i).index()-1;
            return slope==0?Long.toString(base):base+"+(N-"+i+")*"+slope;
        }
        int mid=(lo+hi)>>>1;
        return "if(lt(N,"+changes.get(mid)+"),"+offset(clip,changes,lo,mid)+","+offset(clip,changes,mid,hi)+")";
    }
    public static Storage.Entry save(Tools tools, Settings cfg, Path folder, Snapshot clip, byte[] pcm,
                                     AtomicBoolean cancel) throws IOException, InterruptedException {
        Files.createDirectories(folder);
        long needed = (clip.bytes()+pcm.length)*2 + 8388608;
        if (Files.getFileStore(folder).getUsableSpace() < needed) throw new IOException("Not enough free disk space");
        Path temp = Files.createTempDirectory(folder,".vclip-");
        Path timing = temp.resolve("timing.txt");
        Path video = temp.resolve("stream.h264"), audio = temp.resolve("audio.raw"), mp4 = temp.resolve("clip.part");
        try {
            try (var out = new BufferedOutputStream(Files.newOutputStream(video))) {
                for (var unit : clip.units()) {
                    if (cancel.get()) throw new IOException("Save cancelled");
                    out.write(unit.bytes());
                }
            }
            if(pcm.length>0) Files.write(audio,pcm);
            remux(tools,clip,video,audio,pcm.length>0,timing,mp4,cancel);
            MediaInfo info = MediaInfo.probe(tools,mp4);
            if (!info.codec().equals("h264") || info.width()!=cfg.width() || info.height()!=cfg.height()
                    || Math.abs(info.duration()-clip.seconds()) > .025 || info.audio() != (pcm.length>0))
                throw new IOException("Unexpected MP4 metadata: "+info+" expected "+clip.seconds()+"s");
            Processes.run(List.of(tools.ffmpeg(),"-nostdin","-v","error","-xerror","-threads","1",
                    "-i",mp4.toString(),"-frames:v","1","-f","null","-"),15,cancel);
            if (cancel.get()) throw new IOException("Save cancelled");
            return Storage.publish(mp4,cfg,folder,LocalDateTime.now());
        } finally {
            for (Path p : List.of(video,audio,mp4,timing,temp)) try { Files.deleteIfExists(p); }
            catch (IOException e) { System.getLogger("VClip").log(System.Logger.Level.WARNING,"Temporary file: "+p,e); }
        }
    }

    static void remux(Tools tools, Snapshot clip, Path video, Path audio,boolean hasAudio,
                      Path timing, Path mp4,AtomicBoolean cancel)throws IOException,InterruptedException {
        List<String> cmd = new ArrayList<>(List.of(tools.ffmpeg(),"-nostdin","-v","error","-xerror","-n",
                "-framerate",""+clip.fps(),"-f","h264","-i",video.toString()));
        if (hasAudio) {
            Collections.addAll(cmd,"-f","s16le","-ar","48000","-ac","1","-i",audio.toString(),"-c:a","aac","-b:a","128k");
        }
        // A negative DTS/PTS for the preceding IDR gives decoders pre-roll via an MP4 edit list.
        String step = "1/("+clip.fps()+"*TB)";
        List<Integer> changes=new ArrayList<>(List.of(0));
        // Encode a sustained half-rate capture as one run, not a branch per packet.
        var units=clip.units();
        for(int start=0;start+1<units.size();) {
            long stride=units.get(start+1).index()-units.get(start).index();
            int next=start+2;
            while(next<units.size() && units.get(next).index()-units.get(next-1).index()==stride)next++;
            if(next<units.size())changes.add(next);
            start=next;
        }
        String pts="(N+("+offset(clip,changes,0,changes.size())+"))*"+step;
        String filter="setts=ts='"+pts+"':duration="+step;
        Collections.addAll(cmd,"-c:v","copy");
        // Leave room for paths in the Windows command line. FFmpeg 6 only accepts inline expressions.
        if(filter.length()>24000) {
            Files.writeString(timing,filter);
            Collections.addAll(cmd,"-/bsf:v",timing.toString());
        } else Collections.addAll(cmd,"-bsf:v",filter);
        Collections.addAll(cmd,
                "-video_track_timescale",""+(clip.fps()*1000),"-avoid_negative_ts","disabled",
                "-use_editlist","1","-movflags","+faststart","-f","mp4",mp4.toString());
        Processes.run(cmd,90,cancel);
    }
}
