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
    static String seconds(long ticks){return String.format(Locale.ROOT,"%.7f",ticks/(double)SECOND);}
    static String factor(Part p,Param k){return Double.toString(p.value(k)/100.);}
    // Overlay time starts at the requested project position. Audio time starts at
    // the first decoded sample of each part. Translate both to the source clock.
    static String animated(Part p,Param key,long origin){
        var points=p.keys().stream().filter(k->k.param()==key).toList();
        if(points.isEmpty())return factor(p,key);
        String expr=Double.toString(points.getLast().value()/100.);
        for(int i=points.size()-2;i>=0;i--){
            var left=points.get(i);
            var right=points.get(i+1);
            String u="max(0,(t-("+seconds(p.timeline(left)-origin)+"))/"+
                    seconds(Math.max(1,p.timeline(right)-p.timeline(left)))+")";
            String shape=TimeMap.shape(left,u);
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
        return graph(tools,cut,paths,width,height,fps,seek,cut.duration(),preview,single,false,false,false);
    }
    static List<String> sound(Tools tools,Cut cut,Map<Source,Path> paths,long seek){
        var args=graph(tools,cut,paths,0,0,0,seek,cut.duration(),false,false,true,false,false);
        if(!args.isEmpty())Collections.addAll(args,"-ac","2","-ar","48000","-c:a","pcm_s16le","-f","s16le","pipe:1");
        return args;
    }
    static boolean audible(Cut cut){
        boolean solo=cut.tracks().stream().anyMatch(Track::solo);
        return cut.parts().stream().anyMatch(p->audible(cut.tracks().get(p.lane()),p,solo));
    }
    private static boolean audible(Track track,Part p,boolean solo){
        return !p.held()&&p.source().audio()&&!track.mute()&&(!solo||track.solo())&&
                (p.value(VOLUME)>0||p.keys().stream().anyMatch(k->k.param()==VOLUME));
    }
    static List<String> raw(Tools tools,Cut cut,Map<Source,Path> paths,Span span,int width,int height,int fps,
                            boolean audio,boolean single,boolean display,boolean meters){
        var args=graph(tools,cut,paths,width,height,fps,span.from(),span.end(),true,single,audio,true,meters);
        if(audio)Collections.addAll(args,"-ac","2","-ar","48000","-c:a","pcm_s16le","-f","s16le","pipe:1");
        else Collections.addAll(args,"-frames:v",""+span.frames(),"-an","-pix_fmt",display?"bgr24":"yuv420p",
                        "-threads","1","-f","rawvideo","pipe:1");
        return args;
    }
    private static List<String> graph(Tools tools,Cut cut,Map<Source,Path> paths,int width,int height,int fps,
                              long seek,long end,boolean preview,boolean single,boolean sound,boolean batch,boolean meters){
        long total=end-seek;
        if(total<=0)throw new IllegalArgumentException("The timeline is empty");
        var args=new ArrayList<>(List.of(tools.ffmpeg(),"-nostdin","-v","error","-xerror","-filter_complex_threads","1"));
        if(meters)Collections.addAll(args,"-v","info","-nostats","-hide_banner");
        var filters=new ArrayList<String>();
        if(!sound)filters.add("color=c=black:s="+width+"x"+height+":r="+fps+":d="+seconds(total+(batch?SECOND/fps:0))+"[base0]");
        int input=0,layer=0;
        var audio=new ArrayList<String>();
        boolean solo=cut.tracks().stream().anyMatch(Track::solo);
        var sorted=cut.parts().stream()
                .filter(p->!single||!preview||sound||Span.visibleAt(cut,p,seek))
                .sorted(Comparator.comparingInt(Part::lane)).toList();
        for(var p:sorted){
            var track=cut.tracks().get(p.lane());
            boolean visible=!sound&&video(p.lane())&&!track.hidden();
            boolean audible=(sound||!preview)&&audible(track,p,solo);
            if((!visible&&!audible)||p.end()<=seek||p.start()>=end||(single&&p.start()>seek))continue;
            long from=Math.max(seek,p.start()),start=from-seek,elapsed=from-p.start();
            long in=p.sourceAt(from),duration=Math.min(p.end(),end)-from;
            long out=p.held()?Math.min(p.source().duration(),in+SECOND):Math.max(in+1,p.sourceAt(from+duration));
            long read=p.reversed()?Math.max(0,p.source().duration()-out):in;
            if(p.reversed()&&duration>2*SECOND)throw new IllegalArgumentException("Reverse playback needs a scheduled window");
            Path path=paths.get(p.source());
            boolean still=dev.vclip.storage.Catalog.still(path);
            if(still){
                String decoder=path.toString().toLowerCase(Locale.ROOT).endsWith(".png")?"png":"mjpeg";
                Collections.addAll(args,"-protocol_whitelist","file","-threads","1","-f","image2","-pattern_type","none",
                        "-c:v",decoder,"-framerate",""+fps,"-i",path.toString());
            }else Collections.addAll(args,"-protocol_whitelist","file","-threads","1","-ss",seconds(read),
                    "-t",seconds(Math.max(1,out-in)),"-f",SoundFiles.demux(paths.get(p.source())),"-i",paths.get(p.source()).toString());
            if(visible){
                var chain=new ArrayList<String>();
                if(p.held())chain.add("trim=end_frame=1");
                if(!p.reversed())chain.add(TimeMap.video(p,in));
                Title title=p.source().title();
                boolean typed=title!=null&&title.revealMs()>0;
                if(typed){
                    long reveal=title.revealMs()*SECOND/1000;
                    if(!single)repeatFrame(chain,fps,duration);
                    if(in>=reveal)chain.add("crop=iw/2:ih:0:0");
                    else{
                        String i="type"+input;
                        String elapsedTime="(T+"+seconds(in)+")";
                        // Match the source clock on seeks and splits. Apply the reveal
                        // before clip transforms, then keep the original antialiased alpha.
                        chain.add("format=rgba,split["+i+"pic]["+i+"time];["+i+
                                "time]crop=iw/2:ih:iw/2:0,extractplanes=r["+i+"clock];["+i+
                                "pic]crop=iw/2:ih:0:0,split["+i+"rgb]["+i+"a];["+i+
                                "a]alphaextract["+i+"alpha];["+i+"alpha]["+i+
                                "clock]blend=all_expr='if(lte(B,255*"+elapsedTime+"/"+seconds(reveal)+"),A,0)'"+
                                ":enable='lt(t,"+seconds(reveal-in)+")'["+i+"mask];["+i+"rgb]["+i+"mask]alphamerge");
                    }
                }
                if(p.value(CROP)>0){
                    double ratio=1-p.value(CROP)*.02;
                    chain.add("crop=trunc(iw*"+ratio+"/2)*2:trunc(ih*"+ratio+"/2)*2");
                }
                for(int i=0;i<p.value(ROTATE);i++)chain.add("transpose=clock");
                if(p.value(FLIP_X)>0)chain.add("hflip");
                if(p.value(FLIP_Y)>0)chain.add("vflip");
                int size=Reverse.peak(p);
                int w=Math.max(2,width*size/200*2),h=Math.max(2,height*size/200*2);
                chain.add("scale="+w+":"+h+":force_original_aspect_ratio=decrease:force_divisible_by=2");
                chain.add("setsar=1");
                if(p.reversed()){
                    // Normalize BEFORE buffering. An imported high-rate source
                    // must never exceed the planner's per-layer frame budget.
                    chain.add("format=yuv420p,fps=fps="+fps+":start_time=0:round=near:eof_action=pass,trim=end_frame="+
                            Reverse.frames(out-in,fps)+",reverse,settb=AVTB,setpts=PTS-STARTPTS");
                    chain.add(TimeMap.video(p,in));
                }
                if(!still&&!single&&!p.held()&&p.value(INTERPOLATION)>0)
                    Interpolation.add(chain,tools,p.value(INTERPOLATION),fps,duration);
                // Animated grading needs a new time for each copy of a still.
                boolean repeatEarly=typed||still&&!single&&(LayerEffects.keyed(p,BRIGHTNESS)||LayerEffects.keyed(p,SATURATION));
                if(repeatEarly&&!typed)repeatFrame(chain,fps,duration);
                Grade.filters(p,chain,from);
                LayerEffects.texture(p,chain,input,still);
                chain.add("format=yuva420p");
                // Cache one scaled frame. Never re-read a still from disk per output frame.
                if((still||p.held())&&!single&&!repeatEarly)repeatFrame(chain,fps,duration);
                chain.add("settb=AVTB,setpts=PTS+"+seconds(elapsed)+"/TB");
                LayerEffects.matte(p,chain,input);
                LayerEffects.transition(p,chain,input);
                LayerEffects.transform(p,chain,size);
                chain.add("setpts=PTS+("+seconds(start-elapsed)+")/TB");
                filters.add("["+input+":v:0]"+String.join(",",chain)+"[v"+input+"]");
                LayerEffects.overlay(filters,p,seek,start,input,layer++);
            }
            if(audible){
                var chain=new ArrayList<>(List.of("asetpts=PTS-STARTPTS","aresample=48000","aformat=channel_layouts=stereo"));
                if(p.reversed())chain.add("atrim=duration="+seconds(out-in)+",areverse,asetpts=PTS-STARTPTS");
                // Avoid atempo's overlap window at unity on reverse batch boundaries.
                if(!p.reversed()||p.ramped()||p.value(SPEED)!=100)chain.add(TimeMap.audio(p,in,out,input));
                chain.add("volume='"+animated(p,VOLUME,from)+"':eval=frame");
                if(!track.bypass()){
                    if(p.value(NOISE_REDUCTION)>0)chain.add("afftdn");
                    if(p.value(GATE)>0)chain.add("agate=threshold="+p.value(GATE)/1000.);
                    if(p.value(BASS)!=0)chain.add("bass=g="+p.value(BASS));
                    if(p.value(MID)!=0)chain.add("equalizer=f=1000:t=q:w=1:g="+p.value(MID));
                    if(p.value(TREBLE)!=0)chain.add("treble=g="+p.value(TREBLE));
                    if(p.value(COMPRESSOR)>1)chain.add("acompressor=threshold=0.125:ratio="+p.value(COMPRESSOR));
                    if(p.value(ECHO)>0)chain.add("aecho=0.8:0.8:90:"+factor(p,ECHO));
                }
                if(track.db()!=0)chain.add(level(track.db()));
                if(track.pan()!=0)chain.add(balance(track.pan()/100.));
                if(p.value(PAN)!=0){
                    double pan=p.value(PAN)/100.;
                    chain.add("pan=stereo|c0="+Math.min(1,1-pan)+"*c0|c1="+Math.min(1,1+pan)+"*c1");
                }
                chain.add("atrim=duration="+seconds(duration));
                chain.add("asetpts=PTS+"+seconds(elapsed)+"/TB");
                audioFades(p,chain);
                chain.add("asetpts=PTS-STARTPTS");
                if(meters)chain.add(TrackLevels.tap(p.lane(),from));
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
                ":normalize=0,"+(cut.masterDb()==0?"":level(cut.masterDb())+",")+"alimiter=limit=0.98:level=false:latency=1,apad,atrim=duration="+seconds(total)+"[mix]");
        Collections.addAll(args,"-filter_complex",String.join(";",filters));
        if(!sound)Collections.addAll(args,"-map","[base"+layer+"]");
        if(!audio.isEmpty())Collections.addAll(args,"-map","[mix]");
        if(!batch||sound)Collections.addAll(args,"-t",seconds(total));
        return args;
    }
    private static void repeatFrame(List<String> chain,int fps,long duration){
        chain.add("loop=loop=-1:size=1:start=0");
        chain.add("setpts=N/("+fps+"*TB)");
        chain.add("trim=duration="+seconds(duration));
    }
    private static String level(int db){return db==-60?"volume=0":"volume="+db+"dB";}
    private static String balance(double pan){
        return "pan=stereo|c0="+Math.min(1,1-pan)+"*c0|c1="+Math.min(1,1+pan)+"*c1";
    }
    private static void audioFades(Part p,List<String> chain){
        for(var key:List.of(FADE_IN,FADE_OUT)){
            long ticks=Math.min(p.length(),p.value(key)*SECOND/1000);
            if(ticks>0)chain.add("afade=t="+(key==FADE_IN?"in:st=0":"out:st="+seconds(p.length()-ticks))
                    +":d="+seconds(ticks));
        }
    }
}
