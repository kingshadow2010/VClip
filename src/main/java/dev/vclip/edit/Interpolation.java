package dev.vclip.edit;

import dev.vclip.encoder.*;
import java.io.IOException;
import java.util.List;

/** Probe the installed binary lazily on a decoder worker. Never infer MCI support from a version. */
final class Interpolation {
    private Interpolation(){}
    private record Support(String binary,int level){}
    private static volatile Support cached;

    static String filter(int level,int fps){
        return "minterpolate=fps="+fps+(level==2?
                ":mi_mode=mci:mc_mode=aobmc:me_mode=bidir:vsbmc=1":":mi_mode=blend");
    }
    static int level(Tools tools){
        Support last=cached;
        if(last!=null&&last.binary.equals(tools.ffmpeg()))return last.level;
        for(int mode=2;mode>=1;mode--){
            try{
                Processes.run(List.of(tools.ffmpeg(),"-nostdin","-v","error","-filter_threads","1","-f","lavfi",
                        "-i","testsrc2=s=64x64:r=12:d=0.5","-vf",filter(mode,24),"-f","null","-"),10);
                cached=new Support(tools.ffmpeg(),mode);
                return mode;
            }catch(InterruptedException interrupted){
                Thread.currentThread().interrupt();
                throw new java.util.concurrent.CancellationException("Motion probe interrupted");
            }catch(IOException missing){
                System.getLogger("VClip").log(System.Logger.Level.WARNING,
                        (mode==2?"Motion compensation unavailable, checking blending":"Blending unavailable, repeating frames"),missing);
            }
        }
        cached=new Support(tools.ffmpeg(),0);
        return 0;
    }
    static void add(List<String> chain,Tools tools,int request,int fps,long duration){
        int mode=Math.min(request,level(tools));
        if(mode==0)return;
        // minterpolate needs future frames. Flush with clones and trim on the retimed clock.
        chain.add("format=yuv420p,tpad=stop_mode=clone:stop=4,"+filter(mode,fps)
                +",trim=duration="+Composition.seconds(duration)+",settb=AVTB");
    }
}
