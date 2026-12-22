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
    public static Storage.Entry save(Tools tools, Settings cfg, Path folder, Snapshot clip, byte[] pcm,
                                     AtomicBoolean cancel) throws IOException, InterruptedException {
        Files.createDirectories(folder);
        long needed = (clip.bytes()+pcm.length)*2 + 8388608;
        if (Files.getFileStore(folder).getUsableSpace() < needed) throw new IOException("Not enough free disk space");
        Path temp = Files.createTempDirectory(folder,".vclip-");
        Path video = temp.resolve("stream.h264"), audio = temp.resolve("audio.raw"), mp4 = temp.resolve("clip.part");
        try {
            try (var out = new BufferedOutputStream(Files.newOutputStream(video))) {
                for (var unit : clip.units()) {
                    if (cancel.get()) throw new IOException("Save cancelled");
                    out.write(unit.bytes());
                }
            }
            List<String> cmd = new ArrayList<>(List.of(tools.ffmpeg(),"-nostdin","-v","error","-xerror","-n",
                    "-framerate",""+clip.fps(),"-f","h264","-i",video.toString()));
            if (pcm.length > 0) {
                Files.write(audio,pcm);
                Collections.addAll(cmd,"-f","s16le","-ar","48000","-ac","1","-i",audio.toString(),"-c:a","aac","-b:a","128k");
            }
            // A negative DTS/PTS for the preceding IDR gives decoders pre-roll via an MP4 edit list.
            String step = "1/("+clip.fps()+"*TB)", pts = "(N-"+clip.trim()+")*"+step;
            Collections.addAll(cmd,"-c:v","copy","-bsf:v","setts=pts="+pts+":dts="+pts+":duration="+step,
                    "-video_track_timescale",""+(clip.fps()*1000),"-avoid_negative_ts","disabled",
                    "-use_editlist","1","-movflags","+faststart","-f","mp4",mp4.toString());
            Processes.run(cmd,90,cancel);
            MediaInfo info = MediaInfo.probe(tools,mp4);
            if (!info.codec().equals("h264") || info.width()!=cfg.width() || info.height()!=cfg.height()
                    || Math.abs(info.duration()-clip.seconds()) > .025 || info.audio() != (pcm.length>0))
                throw new IOException("Unexpected MP4 metadata: "+info+" expected "+clip.seconds()+"s");
            Processes.run(List.of(tools.ffmpeg(),"-nostdin","-v","error","-xerror","-threads","1",
                    "-i",mp4.toString(),"-frames:v","1","-f","null","-"),15,cancel);
            if (cancel.get()) throw new IOException("Save cancelled");
            return Storage.publish(mp4,cfg,folder,LocalDateTime.now());
        } finally {
            for (Path p : List.of(video,audio,mp4,temp)) try { Files.deleteIfExists(p); }
            catch (IOException e) { System.getLogger("VClip").log(System.Logger.Level.WARNING,"Temporary file: "+p,e); }
        }
    }
}
