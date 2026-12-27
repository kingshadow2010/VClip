package dev.vclip.edit;

import dev.vclip.encoder.*;
import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import static dev.vclip.edit.Cut.*;
import static dev.vclip.edit.Cut.Param.*;

/** One typed filter graph for the player and exporter. No filenames or user expressions in filter code. */
final class Composition {
    private Composition(){}
    private static String seconds(long ticks){return String.format(Locale.ROOT,"%.7f",ticks/(double)SECOND);}
    private static String factor(Part p,Param k){return Double.toString(p.value(k)/100.);}
    // Overlay time starts at the requested project position. Audio time starts at
    // the first decoded sample of each part. Translate both to the source clock.
    private static String animated(Part p,Param key,long origin){
        var points=p.keys().stream().filter(k->k.param()==key).toList();
        if(points.isEmpty())return factor(p,key);
        String expr=Double.toString(points.getLast().value()/100.);
        for(int i=points.size()-2;i>=0;i--){
            var left=points.get(i);
            var right=points.get(i+1);
            String u="max(0,(t-("+seconds(p.timeline(left)-origin)+"))/"+
                    seconds(Math.max(1,p.timeline(right)-p.timeline(left)))+")";
            String shape=switch(left.curve()){
                case Linear->u;
                case EaseIn->"pow("+u+",2)";
                case EaseOut->"(1-pow(1-"+u+",2))";
            };
            expr="if(lt(t,"+seconds(p.timeline(right)-origin)+"),"+left.value()/100.+"+("+
                (right.value()-left.value())/100.+")*"+shape+","+expr+")";
        }
        return expr;
    }
    static void check(Tools tools)throws IOException,InterruptedException{
        try{
            Processes.run(List.of(tools.ffmpeg(),"-v","error","-nostdin","-f","lavfi","-i","color=s=32x32:d=0.1",
                "-filter_complex","[0:v]split[a][b];[a]eq,fade=in:0:1[x];[x][b]overlay",
                "-frames:v","1","-f","null","-"),10);
        }catch(IOException e){throw new IOException("Video studio needs a full FFmpeg build · set its path in Settings",e);}
    }
    static List<String> build(Tools tools,Cut cut,Map<Source,Path> paths,int width,int height,int fps,
                              long seek,boolean preview,boolean single){
        return graph(tools,cut,paths,width,height,fps,seek,cut.duration(),preview,single,false,false);
    }
    static List<String> sound(Tools tools,Cut cut,Map<Source,Path> paths,long seek){
        var args=graph(tools,cut,paths,0,0,0,seek,cut.duration(),false,false,true,false);
        if(!args.isEmpty())Collections.addAll(args,"-ac","2","-ar","48000","-c:a","pcm_s16le","-f","s16le","pipe:1");
        return args;
    }
    static boolean audible(Cut cut){
        boolean solo=cut.tracks().stream().anyMatch(Track::solo);
        return cut.parts().stream().anyMatch(p->audible(cut.tracks().get(p.lane()),p,solo));
    }
    private static boolean audible(Track track,Part p,boolean solo){
        return p.source().audio()&&!track.mute()&&(!solo||track.solo())&&
                (p.value(VOLUME)>0||p.keys().stream().anyMatch(k->k.param()==VOLUME));
    }
    static List<String> raw(Tools tools,Cut cut,Map<Source,Path> paths,Span span,int width,int height,int fps,
                            boolean audio,boolean single,boolean display){
        var args=graph(tools,cut,paths,width,height,fps,span.from(),span.end(),true,single,audio,true);
        if(audio)Collections.addAll(args,"-ac","2","-ar","48000","-c:a","pcm_s16le","-f","s16le","pipe:1");
        else Collections.addAll(args,"-frames:v",""+span.frames(),"-an","-pix_fmt",display?"bgr24":"yuv420p",
                        "-threads","1","-f","rawvideo","pipe:1");
        return args;
    }
    private static List<String> graph(Tools tools,Cut cut,Map<Source,Path> paths,int width,int height,int fps,
                              long seek,long end,boolean preview,boolean single,boolean sound,boolean batch){
        long total=end-seek;
        if(total<=0)throw new IllegalArgumentException("The timeline is empty");
        var args=new ArrayList<>(List.of(tools.ffmpeg(),"-nostdin","-v","error","-xerror","-filter_complex_threads","1"));
        var filters=new ArrayList<String>();
        if(!sound)filters.add("color=c=black:s="+width+"x"+height+":r="+fps+":d="+seconds(total+(batch?SECOND/fps:0))+"[base0]");
        int input=0,layer=0;
        var audio=new ArrayList<String>();
        boolean solo=cut.tracks().stream().anyMatch(Track::solo);
        var sorted=cut.parts().stream().sorted(Comparator.comparingInt(Part::lane)).toList();
        for(var p:sorted){
            var track=cut.tracks().get(p.lane());
            boolean visible=!sound&&video(p.lane())&&!track.hidden();
            boolean audible=(sound||!preview)&&audible(track,p,solo);
            if((!visible&&!audible)||p.end()<=seek||p.start()>=end||(single&&p.start()>seek))continue;
            long from=Math.max(seek,p.start()),start=from-seek,elapsed=from-p.start();
            long in=p.sourceAt(from),duration=Math.min(p.end(),end)-from;
            String speed=factor(p,SPEED);
            Path path=paths.get(p.source());
            boolean still=dev.vclip.storage.Catalog.still(path);
            if(still){
                String decoder=path.toString().toLowerCase(Locale.ROOT).endsWith(".png")?"png":"mjpeg";
                Collections.addAll(args,"-protocol_whitelist","file","-threads","1","-f","image2","-pattern_type","none",
                        "-c:v",decoder,"-framerate",""+fps,"-i",path.toString());
            }else Collections.addAll(args,"-protocol_whitelist","file","-threads","1","-ss",seconds(in),
                    "-t",seconds(Math.max(1,p.sourceAt(from+duration)-in)),"-f","mov","-i",paths.get(p.source()).toString());
            if(visible){
                var chain=new ArrayList<String>();
                chain.add("setpts=(PTS-STARTPTS)/"+speed);
                if(p.value(CROP)>0){
                    double ratio=1-p.value(CROP)*.02;
                    chain.add("crop=trunc(iw*"+ratio+"/2)*2:trunc(ih*"+ratio+"/2)*2");
                }
                for(int i=0;i<p.value(ROTATE);i++)chain.add("transpose=clock");
                if(p.value(FLIP_X)>0)chain.add("hflip");
                if(p.value(FLIP_Y)>0)chain.add("vflip");
                int w=Math.max(2,width*p.value(SCALE)/200*2),h=Math.max(2,height*p.value(SCALE)/200*2);
                chain.add("scale="+w+":"+h+":force_original_aspect_ratio=decrease:force_divisible_by=2");
                chain.add("setsar=1");
                if(p.value(BRIGHTNESS)!=0||p.value(CONTRAST)!=100||p.value(SATURATION)!=100||p.value(GAMMA)!=100)
                    chain.add("eq=brightness="+factor(p,BRIGHTNESS)+":contrast="+factor(p,CONTRAST)+
                            ":saturation="+factor(p,SATURATION)+":gamma="+factor(p,GAMMA));
                if(p.value(EXPOSURE)!=0)chain.add("exposure=exposure="+factor(p,EXPOSURE));
                if(p.value(HUE)!=0)chain.add("hue=h="+p.value(HUE));
                if(p.value(SHADOWS)!=0||p.value(HIGHLIGHTS)!=0){
                    String low=factor(p,SHADOWS),high=factor(p,HIGHLIGHTS);
                    chain.add("colorbalance=rs="+low+":gs="+low+":bs="+low+":rh="+high+":gh="+high+":bh="+high);
                }
                if(p.value(TEMPERATURE)!=0||p.value(TINT)!=0||p.value(RED)!=0||p.value(GREEN)!=0||p.value(BLUE)!=0){
                    double warm=p.value(TEMPERATURE)/200.;
                    chain.add("colorchannelmixer=rr="+Math.max(0,1+warm+p.value(RED)/100.)+
                        ":gg="+Math.max(0,1-p.value(TINT)/200.+p.value(GREEN)/100.)+
                        ":bb="+Math.max(0,1-warm+p.value(BLUE)/100.));
                }
                if(p.value(PIXEL_SIZE)>1)chain.add("pixelize=w="+p.value(PIXEL_SIZE)+":h="+p.value(PIXEL_SIZE));
                if(p.value(DISTORTION)!=0)chain.add("lenscorrection=k1="+factor(p,DISTORTION));
                if(p.value(GRAIN)>0)chain.add("noise=alls="+p.value(GRAIN)+":allf=t+u:all_seed=42");
                if(p.value(OPACITY)!=100)chain.add("format=rgba,colorchannelmixer=aa="+factor(p,OPACITY));
                if(p.value(BLUR)>0)chain.add("gblur=sigma="+p.value(BLUR));
                if(p.value(SHARPEN)>0)chain.add("unsharp=5:5:"+p.value(SHARPEN));
                if(p.value(VIGNETTE)>0)chain.add("vignette");
                chain.add("format=yuva420p");
                // Cache one scaled frame. Never re-read a still from disk per output frame.
                if(still&&!single){
                    chain.add("loop=loop=-1:size=1:start=0");
                    chain.add("setpts=N/("+fps+"*TB)");
                    chain.add("trim=duration="+seconds(duration));
                }
                chain.add("setpts=PTS+"+seconds(elapsed)+"/TB");
                fades(p,chain,false);
                chain.add("setpts=PTS+("+seconds(start-elapsed)+")/TB");
                filters.add("["+input+":v:0]"+String.join(",",chain)+"[v"+input+"]");
                String position="x='(W-w)/2+W*"+animated(p,X,seek)+"':y='(H-h)/2+H*"+animated(p,Y,seek)+"'";
                filters.add("[base"+layer+"][v"+input+"]overlay="+position+":eof_action=repeat:enable='gte(t,"+
                        seconds(start)+")*lt(t,"+seconds(p.end()-seek)+")'[base"+(++layer)+"]");
            }
            if(audible){
                var chain=new ArrayList<>(List.of("asetpts=PTS-STARTPTS","aresample=48000",
                        "aformat=channel_layouts=stereo","atempo="+speed,"volume='"+animated(p,VOLUME,from)+"':eval=frame"));
                if(p.value(NOISE_REDUCTION)>0)chain.add("afftdn");
                if(p.value(GATE)>0)chain.add("agate=threshold="+p.value(GATE)/1000.);
                if(p.value(BASS)!=0)chain.add("bass=g="+p.value(BASS));
                if(p.value(MID)!=0)chain.add("equalizer=f=1000:t=q:w=1:g="+p.value(MID));
                if(p.value(TREBLE)!=0)chain.add("treble=g="+p.value(TREBLE));
                if(p.value(COMPRESSOR)>1)chain.add("acompressor=threshold=0.125:ratio="+p.value(COMPRESSOR));
                if(p.value(ECHO)>0)chain.add("aecho=0.8:0.8:90:"+factor(p,ECHO));
                if(p.value(PAN)!=0){
                    double pan=p.value(PAN)/100.;
                    chain.add("pan=stereo|c0="+Math.min(1,1-pan)+"*c0|c1="+Math.min(1,1+pan)+"*c1");
                }
                chain.add("atrim=duration="+seconds(duration));
                chain.add("asetpts=PTS+"+seconds(elapsed)+"/TB");
                fades(p,chain,true);
                chain.add("asetpts=PTS-STARTPTS");
                chain.add("adelay="+Math.round(start*48000./SECOND)+"S:all=1");
                String label="[a"+input+"]";
                filters.add("["+input+":a:0]"+String.join(",",chain)+label);
                audio.add(label);
            }
            input++;
        }
        if(sound&&audio.isEmpty()){
            if(!batch)return List.of();
            filters.add("anullsrc=r=48000:cl=stereo:d="+seconds(total)+"[silence]");
            audio.add("[silence]");
        }
        if(layer==0&&audio.isEmpty()&&!preview)throw new IllegalArgumentException("Enable a video or audio track");
        if(!audio.isEmpty())filters.add(String.join("",audio)+"amix=inputs="+audio.size()+
                ":normalize=0,alimiter=limit=0.98:level=false:latency=1,apad,atrim=duration="+seconds(total)+"[mix]");
        Collections.addAll(args,"-filter_complex",String.join(";",filters));
        if(!sound)Collections.addAll(args,"-map","[base"+layer+"]");
        if(!audio.isEmpty())Collections.addAll(args,"-map","[mix]");
        if(!batch||sound)Collections.addAll(args,"-t",seconds(total));
        return args;
    }
    private static void fades(Part p,List<String> chain,boolean audio){
        for(var key:List.of(FADE_IN,FADE_OUT)){
            long ticks=Math.min(p.length(),p.value(key)*SECOND/1000);
            if(ticks>0)chain.add((audio?"afade":"fade")+"=t="+(key==FADE_IN?"in:st=0":"out:st="+seconds(p.length()-ticks))
                    +":d="+seconds(ticks)+(audio?"":":alpha=1"));
        }
    }
}
