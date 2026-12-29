package dev.vclip.edit;

import dev.vclip.encoder.Processes;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Pattern;

/** Playback-only post-fader taps. A fixed ring per strip absorbs FFmpeg read-ahead.
 * Use the output device clock for display, never the time a log message arrived. */
final class TrackLevels {
    private static final int WINDOW=2400, SLOTS=256; // 50 ms at 48 kHz
    private final long[][] stamps;
    private final float[][] peaks;
    private final long origin;
    private record Capability(String binary,boolean available) {}
    private static volatile Capability cached;

    // Probe once per configured FFmpeg, on the preview worker. A minimal build can still play the mix.
    static boolean supported(String ffmpeg)throws InterruptedException{
        var known=cached;
        if(known!=null&&known.binary.equals(ffmpeg))return known.available;
        try{
            Processes.run(List.of(ffmpeg,"-v","error","-nostdin","-f","lavfi","-i","anullsrc=d=0.05:r=48000",
                    "-filter_complex","[0:a]"+tap(0,0,0),"-f","null","-"),5);
            cached=new Capability(ffmpeg,true);
            return true;
        }catch(IOException failed){
            System.getLogger("VClip").log(System.Logger.Level.WARNING,"Strip meters unavailable",failed);
            cached=new Capability(ffmpeg,false);
            return false;
        }
    }

    TrackLevels(int channels,long start){
        origin=start;
        stamps=new long[channels][SLOTS];
        peaks=new float[channels][SLOTS];
        for(var row:stamps)Arrays.fill(row,-1);
    }
    private synchronized void put(int lane,long offset,long frame,double db){
        if(!Double.isFinite(db)||lane<0||lane>=peaks.length||offset<origin||frame<0)return;
        long bucket=(offset-origin)/(Cut.SECOND/20)+frame;
        int slot=(int)(bucket%SLOTS);
        if(stamps[lane][slot]>bucket)return;
        float value=(float)Math.pow(10,db/20);
        peaks[lane][slot]=stamps[lane][slot]==bucket?Math.max(value,peaks[lane][slot]):value;
        stamps[lane][slot]=bucket;
    }
    synchronized float peak(int lane,long playedSamples,int history){
        if(lane<0||lane>=peaks.length)return 0;
        long end=playedSamples/WINDOW;
        float peak=0;
        for(long t=end;t>=0&&t>end-history;t--){
            int i=(int)(t%SLOTS);
            if(stamps[lane][i]==t)peak=Math.max(peak,peaks[lane][i]);
        }
        return peak;
    }

    // Meter a side branch so frame grouping, gain and limiter behavior in the mix stay unchanged.
    static String tap(int input,int lane,long from){
        return "asplit=2[pass"+input+"][tap"+input+"];[tap"+input+"]asetnsamples=n="+WINDOW+
                ":p=0,astats=metadata=1:reset=1:measure_perchannel=none:measure_overall=Peak_level,"+
                "ametadata@vc"+lane+"_"+from+"=mode=print:key=lavfi.astats.Overall.Peak_level,anullsink;[pass"+input+"]anull";
    }

    private static final Pattern META=Pattern.compile(
            "^\\[ametadata@vc(\\d+)_(\\d+) @ [^]]+] (?:frame:(\\d+).*|lavfi\\.astats\\.Overall\\.Peak_level=([-+.0-9eE]+))$");
    Thread drain(InputStream pipe,Processes.Tail tail){
        return Thread.ofPlatform().daemon().name("VClip strip meters").start(()->{
            try(var reader=new BufferedReader(new InputStreamReader(pipe,StandardCharsets.UTF_8))){
                // Per-process state only. Concurrent segments may report frames in different orders.
                Map<String,Long> frames=new HashMap<>();
                for(String line;(line=reader.readLine())!=null;){
                    if(!line.startsWith("[ametadata@vc")){
                        if(!line.startsWith("[Parsed_astats_"))tail.write((line+"\n").getBytes(StandardCharsets.UTF_8));
                        continue;
                    }
                    var match=META.matcher(line);
                    if(!match.matches())continue;
                    try{
                        String key=match.group(1)+"_"+match.group(2);
                        if(match.group(3)!=null)frames.put(key,Long.parseLong(match.group(3)));
                        else put(Integer.parseInt(match.group(1)),Long.parseLong(match.group(2)),
                                frames.getOrDefault(key,-1L),Double.parseDouble(match.group(4)));
                    }catch(NumberFormatException invalid){
                        System.getLogger("VClip").log(System.Logger.Level.DEBUG,"Unexpected meter value",invalid);
                    }
                }
            }catch(IOException closed){
                System.getLogger("VClip").log(System.Logger.Level.DEBUG,"Audio meter pipe closed",closed);
            }
        });
    }
}
