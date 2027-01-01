package dev.vclip.gui;

import dev.vclip.edit.*;
import dev.vclip.storage.*;
import java.util.*;
import java.util.function.Supplier;
import static dev.vclip.edit.Cut.*;
import static dev.vclip.edit.Cut.Param.*;
import static dev.vclip.gui.Canvas.*;

final class VideoWorkspace {
    private final Studio ui;
    private final MediaDock bin;
    private final ColorPanel color;
    private final LayerPanel layers;
    private final MotionPanel motion;
    private int inspectorWidth,binWidth,resizing;
    void drag(int x,int y){
        if(color.drag(x,y)||layers.drag(x))return;
        if(resizing==0){ruler.drag(x,y);return;}
        if(resizing==1)inspectorWidth=Math.clamp(ui.W-x-16,230,Math.min(400,ui.W/3));
        else binWidth=Math.clamp(x-16,205,Math.min(336,ui.W/4));
        ui.dirty=true;
    }
    void release(){
        color.release();
        layers.release();
        resizing=0;
        ruler.release();
    }
    void context(int x,int y){
        if(full||!ruler.selectAt(x,y))return;
        var choices=new ArrayList<>(List.of("Split","Trim start","Trim end","Duplicate","Join next","Delete"));
        if(video(s.part().lane())&&!s.part().held()&&s.part().source().audio())choices.add("Extract audio");
        if(s.tracking())choices.add("Cancel tracking");
        else if(s.part().value(MASK)>0&&video(s.part().lane()))choices.add("Track mask");
        if(s.part().source().title()!=null)choices.add("Titles & captions");
        ui.choose("Segment   /   "+clock(s.time),choices,"",this::parts);
    }
    private void handle(int x,int bottom,int panel){
        boolean hot=ui.hit(x,100,10,bottom-100,"Drag to resize",()->resizing=panel);
        ui.round(x+4,(100+bottom)/2-16,2,32,1,hot||resizing==panel?LILAC:LINE);
    }
    final VideoSession s;
    final TimelinePane ruler;
    private boolean full;
    // While playing, the Minecraft adapter can composite a small video texture
    // over the retained interface. The headless renderer still draws the complete scene.
    boolean externalMonitor;
    // Set only when the retained canvas has left the time display and playhead blank.
    boolean transport;
    boolean exportStrip;
    private boolean canRetainExport(){
        // A tooltip can extend 41 pixels above the cursor. Keep the original
        // layer order when a tooltip or dialog might cover the strip.
        int top=ui.H-216;
        return externalMonitor&&s.export.running&&!full&&ui.modal==null&&!s.voicing()&&!s.tracking()
                &&(ui.my<top-48||ui.my>top+42);
    }
    String exportLabel(){
        var job=s.export;
        return (int)(100*job.progress)+"%   "+job.status+job.remaining();
    }
    long transportDuration;
    private boolean canRetain(){
        return overlay()&&!motion.open&&mode!=Mode.Color;
    }
    int monitorX,monitorY,monitorW,monitorH;
    boolean overlay(){return mode!=Mode.Audio&&externalMonitor&&!full&&ui.modal==null&&s.player.playing&&!s.player.loading&&s.player.frame!=null;}
    void syncClock(){
        var f=s.player.frame;
        if(f!=null&&s.player.playing&&!s.player.loading&&f.time()>=s.time)s.time=f.time();
    }
    private int width,height,rate,audio,fps;
    private MovieExport.Codec codec;
    private boolean hardware=true;
    private dev.vclip.edit.Monitor.Frame shown;

    VideoWorkspace(Studio ui,Cut cut,String name){
        this.ui=ui;bin=new MediaDock(ui);
        s=new VideoSession(ui.engine.library,cut,name,ui.engine.settings());
        ruler=new TimelinePane(ui,s);
        color=new ColorPanel(ui,s,this::animate);
        layers=new LayerPanel(ui,s,this::animate);
        motion=new MotionPanel(ui,s,ruler);
        loadProfile();
    }
    private boolean wasPlaying,wasWriting;
    boolean idle(){if(s.voicing()||s.tracking())return false;
        return !ruler.waiting&&!bin.waiting&&ui.engine.settings().editorSuspend&&ui.modal==null
                &&(!s.player.playing||transport&&canRetain())&&(!s.export.running||exportStrip)&&!s.writing;
    }
    private long nextActivity;
    boolean redraw(){return transport!=canRetain()||(transport&&ruler.playhead()<0)||(s.voicing()||s.tracking())&&System.nanoTime()>=nextActivity||s.ready()&&ui.modal==null||ruler.changed()||wasWriting!=s.writing||wasPlaying!=s.player.playing||(mode==Mode.Audio&&s.player.playing?mixer.due():!overlay()&&shown!=s.player.frame)||wasBuilding!=s.player.building||wasLoading!=s.player.loading||
                wasRunning!=s.export.running||exportStrip!=canRetainExport()||!lastStatus.equals(s.status);}
    boolean exit(){
        if(full){full=false;return false;}
        if(s.export.running||s.writing){ui.message("Job in progress","Finish saving or cancel the export before leaving.");return false;}
        if(s.changed()){
            ui.confirm("Leave without saving?","Save the project first to keep a named copy.","Leave",ui::dispose);
            return false;
        }
        return true;
    }
    private void save(boolean copy){
        if(s.name==null||copy||s.name.startsWith("Recovery ")){
            ui.edit("Save project as","Choose a new name for this timeline","",v->s.save(v,false,this::refresh));
        }else s.save(s.name,true,this::refresh);
    }
    private void refresh(){ui.engine.library.refresh(ui.engine.settings());}
    private void modify(Supplier<Cut> action){
        try{s.apply(action.get());}catch(IllegalArgumentException e){s.status=e.getMessage();}
    }
    private void parts(String action){
        var p=s.part();int i=s.selected;Cut c=s.cut();
        if(p==null)return;
        switch(action){
            case "Cancel tracking"->s.cancelTracking();
            case "Track mask"->ui.choose("Track centre patch · entire segment",
                    List.of("Forward from start","Backward from end"),"",dir->
                    ui.confirm("Replace mask X and Y curves?","Track a textured centre. Undo restores the previous animation.",
                            "Track",()->s.trackMask(dir.startsWith("Backward"))));
            case "Titles & captions"->new Captions(ui,s).open();
            case "Split"->modify(()->c.split(i,s.time));
            case "Trim start"->modify(()->c.replace(i,p.range(s.time,p.end())));
            case "Trim end"->modify(()->c.replace(i,p.range(p.start(),s.time)));
            case "Join next"->modify(()->c.join(i));
            case "Duplicate"->modify(()->c.replace(-1,p.place(p.lane(),p.end()).link(0)));
            case "Delete"->ruler.action("Delete");
            case "Extract audio"->modify(()->c.replace(i,p.clear(VOLUME).adjust(VOLUME,0),p.place(2,p.start())));
            case "Move to playhead"->modify(()->c.replace(i,p.place(p.lane(),s.time)));
        }
    }
    private void animate(Part p){
        animate(p,video(p.lane())?X:VOLUME);
    }
    private void animate(Part p,Param key){
        color.finishCompare();
        mode=Mode.Edit;
        motion.show(p,key);
    }
    private void add(){
        var clips=ui.engine.library.media;

        var names=java.util.stream.IntStream.range(0,clips.size()).mapToObj(i->(i+1)+"   "+clips.get(i).name()).toList();
        var options=new ArrayList<>(names);
        options.addFirst(s.voicing()?"Stop voice-over":"Record voice-over");
        options.addFirst("Add audio");
        options.addFirst("Titles & captions");
        ui.choose("Add at playhead",options,"",choice->{
            if(choice.equals(options.getFirst()))new Captions(ui,s).open();
            else if(choice.equals("Add audio"))sounds();
            else if(choice.equals("Record voice-over"))voice();
            else if(choice.equals("Stop voice-over"))s.stopVoice();
            else insert(clips.get(names.indexOf(choice)));
        });
    }
    private void audioLane(java.util.function.IntConsumer chosen){
        var tracks=s.cut().lanes(true);
        var available=java.util.stream.IntStream.range(0,tracks.size())
                .filter(i->!video(i)&&!s.cut().tracks().get(i).locked()).mapToObj(tracks::get).toList();
        if(available.isEmpty()){ui.message("No free lane","Unlock an audio track first");return;}
        ui.choose("Audio lane at playhead",available,"",name->chosen.accept(tracks.indexOf(name)));
    }
    private void sounds(){
        var lib=ui.engine.library;
        s.inspect(()->{
            java.nio.file.Files.createDirectories(lib.audioFolder());
            return lib.scanAudio();
        },files->{
            var names=new ArrayList<String>();
            names.add("Open audio folder");
            for(var file:files)names.add(file.name());
            ui.choose("Add audio  /  WAV, MP3, M4A, FLAC",names,"",name->{
                if(name.equals(names.getFirst()))lib.open(lib.audioFolder());
                else audioLane(lane->{
                    long at=s.time;
                    var entry=files.get(names.indexOf(name)-1);
                    s.inspect(()->SoundFiles.probe(s.tools,entry),source->s.addSound(source,lane,at));
                });
            });
        });
    }
    private void voice(){
        s.inspect(dev.vclip.audio.AudioHistory::devices,devices->{
            if(devices.isEmpty()){ui.message("No microphone","Check input permissions and connect a 48 kHz microphone.");return;}
            ui.choose("Voice-over input",devices,"",device->audioLane(lane->{
                long start=s.time;
                ui.confirm("Start microphone recording?","Record to "+laneName(lane)+" at playhead. Click the mic meter to stop.",
                        "Record",()->s.recordVoice(device,lane,start));
            }));
        });
    }
    private void insert(Storage.Entry entry){
            var d=ui.engine.library.detail(entry);
            if(d==null||d.info()==null){ui.message("Media unavailable",d==null?"Loading metadata · try again shortly":d.error());return;}
            ui.choose("Choose destination track",s.cut().lanes(d.info().audio()),"",lane->{
                int before=s.cut().parts().size();
                modify(()->{
                    var source=Source.from(entry,d.info());
                    return s.cut().replace(-1,new Part(source,s.cut().lanes(true).indexOf(lane),s.time,0,source.duration(),Map.of()));
                });
                if(s.cut().parts().size()>before)s.selected=before;
            });
    }
    static String label(Param p){
        if(p==ROTATE)return "Quarter turns";
        if(p==MASK_W)return "Mask width";
        if(p==MASK_H)return "Mask height";
        if(p==MASK_X)return "Mask X";
        if(p==MASK_Y)return "Mask Y";
        String text=p.name().replace('_',' ').toLowerCase(Locale.ROOT);
        return Character.toUpperCase(text.charAt(0))+text.substring(1);
    }
    private void params(String title,Param... keys){
        Part p=s.part();
        var options=Arrays.stream(keys).map(k->label(k)+"     "+
                (p.keys().stream().anyMatch(point->point.param()==k)?"Animated":p.value(k))).toList();
        ui.choose(title,options,"",v->{
            var key=keys[options.indexOf(v)];
            if(p.keys().stream().anyMatch(point->point.param()==key)){
                animate(p,key);
                return;
            }
            if(key.min==0&&key.max==1){modify(()->s.cut().replace(s.selected,p.adjust(key,1-p.value(key))));return;}
            String unit=switch(key){
                case HUE->"degrees";
                case BASS,MID,TREBLE->"dB";
                case COMPRESSOR->"ratio to 1";
                case EXPOSURE->"hundredths of a stop";
                case PIXEL_SIZE->"pixels (0 or 1 disables)";
                case ROTATE->"quarter turns clockwise";
                case ROTATION->"degrees clockwise";
                case FADE_IN,FADE_OUT->"milliseconds";
                case BLUR,SHARPEN->"strength";
                default->"percent";
            };
            ui.edit(label(key),key.min+" to "+key.max+" "+unit+" · default "+key.initial,""+p.value(key),n->
                    s.apply(s.cut().replace(s.selected,p.adjust(key,Integer.parseInt(n)))));
        });
    }
    private void loadProfile(){
        var p=s.cut().output();
        width=p.width();height=p.height();fps=p.fps();rate=p.megabits();audio=p.audioK();hardware=p.hardware();codec=p.codec();
    }
    private void queue(){
        var jobs=s.export.items();
        var choices=new java.util.ArrayList<String>();
        choices.add("Add another export…");
        for(var job:jobs)choices.add("#"+job.id()+"   "+job.state()+"   ·   "+job.name());
        ui.choose("Export queue   /   This session",choices,"",v->{
            int index=choices.indexOf(v)-1;
            if(index<0){settings();return;}
            var job=jobs.get(index);
            var actions=switch(job.state()){
                case Pending -> List.of("Move to front","Remove from queue","Details");
                case Running -> List.of("Cancel export","Details");
                default -> List.of("Details","Export again");
            };
            ui.choose("#"+job.id()+"   ·   "+job.state(),actions,"",a->{
                if(a.equals("Details")){ui.details(job.name(),job.detail());return;}
                try{
                    switch(a){
                        case "Move to front" -> s.export.first(job.id());
                        case "Export again" -> s.export.retry(job.id());
                        default -> s.export.cancel(job.id());
                    }
                    queue();
                }catch(IllegalStateException full){ui.message("Export queue",full.getMessage());}
            });
        });
    }
    private void settings(){
        var profile=new MovieExport.Profile(width,height,fps,rate,audio,hardware,codec);
        if(!s.cut().output().equals(profile))s.apply(s.cut().delivery(profile));
        List<String> options=List.of("Export MP4   ·   "+height+"p   ·   "+fps+" FPS",
                "Resolution     "+width+" × "+height,"Frame rate     "+fps,"Video bitrate     "+rate+" Mbps",
                "Audio bitrate     "+audio+" kbps","Codec     "+codec+(codec==MovieExport.Codec.H264&&hardware?" · Auto":" · Software"),
                "Destination     "+ui.engine.settings().exportDirectory,"Quality presets","Queue and history");
        ui.choose(codec+"  /  AAC",options,"",v->{
            switch(options.indexOf(v)){
                case 0 -> {
                    s.player.stop();s.status="";

                    try{s.export.start(s.tools,ui.engine.library.editorMedia(),s.cut(),profile,ui.engine.library.exports(ui.engine.settings()),
                            s.name==null?"VClip-edit":s.name,path->{ui.engine.notice("Exported · "+path.getFileName());refresh();});}
                    catch(IllegalStateException full){ui.message("Export queue",full.getMessage());}
                }
                case 1 -> ui.choose("Output size",List.of("480","720","1080","1440","2160","Custom"),""+height,choice->{
                    if(choice.equals("Custom"))ui.edit("Custom resolution","Even dimensions · 160x90 to 3840x2160",width+"x"+height,t->{
                        var dims=t.toLowerCase(Locale.ROOT).split("x",-1);
                        if(dims.length!=2)throw new IllegalArgumentException("Use width x height");
                        int x=Integer.parseInt(dims[0].strip()),y=Integer.parseInt(dims[1].strip());
                        if(x<160||y<90||x>3840||y>2160||x%2!=0||y%2!=0)throw new IllegalArgumentException("Use even dimensions within range");
                        width=x;height=y;settings();
                    });
                    else{height=Integer.parseInt(choice);width=height==480?854:height*16/9;settings();}
                });
                case 2 -> ui.edit("Frame rate","Whole frames per second · 1 to 120",""+fps,t->{
                    int n=Integer.parseInt(t);
                    if(n<1||n>120)throw new IllegalArgumentException("Choose 1–120 FPS");
                    fps=n;settings();
                });
                case 3 -> ui.edit("Video bitrate","1 to 100 Mbps",""+rate,t->{
                    int n=Integer.parseInt(t);
                    if(n<1||n>100)throw new IllegalArgumentException("Choose 1–100 Mbps");
                    rate=n;settings();
                });
                case 4 -> number("AAC bitrate",List.of(96,128,160,192,256,320),audio,n->audio=n);
                case 5 -> ui.choose("Requires matching FFmpeg encoder",List.of("H.264 automatic","H.264 software","HEVC · libx265","AV1 · libaom"),"",choice->{
                    codec=choice.startsWith("HEVC")?MovieExport.Codec.HEVC:choice.startsWith("AV1")?MovieExport.Codec.AV1:MovieExport.Codec.H264;
                    hardware=choice.endsWith("automatic");settings();
                });
                case 7 -> ui.choose("Quality preset",List.of("Compact   ·   4 Mbps","Balanced   ·   10 Mbps","High   ·   24 Mbps","Master   ·   60 Mbps"),"",v2->{
                    rate=switch(v2.split(" ")[0]){case "Compact"->4;case "Balanced"->10;case "High"->24;default->60;};
                    settings();
                });
                case 8 -> queue();
                case 6 -> ui.details("Change in Storage",ui.engine.library.exports(ui.engine.settings()).toString());
            }
        });
    }
    private void number(String title,List<Integer> values,int initial,java.util.function.IntConsumer set){
        ui.choose(title,values.stream().map(Object::toString).toList(),""+initial,v->{set.accept(Integer.parseInt(v));settings();});
    }
    void shortcut(String action){
        switch(action){
            case "Play"->{if(s.player.playing)s.player.stop();else s.preview(true);}
            case "Previous","Next"->{s.seek(s.time+(action.equals("Previous")?-1:1)*s.cut().frame());ruler.follow();}
            case "Select","Multi","Blade","Group","Ungroup"->ruler.action(action);
            case "Mark"->modify(()->s.cut().mark(s.time));
            case "Save"->save(false);
            default->parts(action);
        }
    }
    static String clock(long t){
        return String.format(Locale.ROOT,"%02d:%02d.%03d",t/SECOND/60,t/SECOND%60,t%SECOND*1000/SECOND);
    }
    private void picture(int x,int y,int width,int height){
        ui.round(x,y,width,height,10,0x050609);
        if(shown!=null){
            double aspect=shown.image().getWidth()/(double)shown.image().getHeight();
            int w=Math.min(width,(int)Math.round(height*aspect)),h=Math.min(height,(int)Math.round(w/aspect));
            monitorX=x+(width-w)/2;monitorY=y+(height-h)/2;monitorW=w;monitorH=h;
            if(!overlay())ui.g.drawImage(shown.image(),monitorX,monitorY,w,h,null);
        }
        if(shown==null||s.player.loading)ui.center(s.player.loading?"Decoding…":s.status.isBlank()?"Add a clip to begin":s.status,
                x+15,y+height/2,width-30,14,INK,true);
    }
    private enum Mode { Media, Cut, Edit, Effects, Composite, Color, Audio, Export }
    private final Mixer mixer=new Mixer();
    private Mode mode=Mode.Edit;
    private boolean wasBuilding,wasLoading,wasRunning;
    private String lastStatus="";
    private int left,row,wide;
    private void tool(String label,Runnable action){
        boolean hot=ui.hit(left,row,wide,30,label,action);
        ui.round(left,row,wide,30,6,hot?ui.tint(FIELD,0x384038):0x22262b);
        ui.text(label,left+11,row+15,13,action==null?MUTED:hot?LILAC:INK,true,wide-37);
        if(action!=null)ui.icon("next",left+wide-24,row+8,14,hot?LILAC:MUTED);
        row+=35;
    }
    private void proxy(Part part){
        ui.choose("Build local preview proxy",List.of("320 px","640 px","960 px"),"",v->{
            s.status="Preparing proxy · seek to cancel";
            s.player.prepare(s.tools,ui.engine.library.media,part.source(),Integer.parseInt(v.split(" ")[0]),msg->s.status=msg);
        });
    }
    private void inspector(int w,int bottom,Part p){
        wasBuilding=s.player.building;wasLoading=s.player.loading;wasRunning=s.export.running;lastStatus=s.status;
        int pane=Math.clamp(inspectorWidth==0?Math.min(288,w/4):inspectorWidth,230,Math.min(400,w/3));
        int start=w-pane-16,step=(w-32)/Mode.values().length;
        String[] icons={"Media library","film","edit","Settings","photo","Recording","Audio","save"};
        ui.round(16,57,w-32,35,9,NAV);
        for(var tab:Mode.values()){
            int x=16+tab.ordinal()*step;
            boolean hot=ui.hit(x,57,step,35,tab.name(),()->{if(tab!=Mode.Color)color.finishCompare();motion.open=false;mode=tab;});
            if(hot||mode==tab)ui.round(x+1,58,step-2,33,8,mode==tab?FIELD:LINE);
            int offset=x+(step-ui.length(tab.name(),13,true)-24)/2;
            ui.icon(icons[tab.ordinal()],offset,66,16,mode==tab?LILAC:SUB);
            ui.text(tab.name(),offset+23,74,13,mode==tab?LILAC:SUB,true,step-25);
            if(tab==mode)ui.round(x+step/2-16,89,32,2,1,LILAC);
        }
        bin.waiting=false;
        int monitor=16;
        boolean browserFits=w>=1130&&mode!=Mode.Audio&&(mode!=Mode.Composite||bottom>=339);
        if(browserFits||mode==Mode.Media||mode==Mode.Color){
            int size=Math.clamp(binWidth==0?w/5:binWidth,205,Math.min(336,w/4));
            if(mode==Mode.Color)color.scope(shown==null?null:shown.image(),size,bottom);
            else if(mode==Mode.Composite||mode==Mode.Effects)layers.browser(mode==Mode.Composite,size,bottom);
            else bin.draw(size,bottom,this::insert);
            handle(16+size,bottom,2);
            monitor+=size+10;
        }
        handle(start-10,bottom,1);
        if(mode==Mode.Audio)mixer.draw(ui,s,monitor,100,start-monitor-10,bottom-100);
        else picture(monitor,100,start-monitor-10,bottom-100);
        ui.panel(start,100,pane,bottom-100);
        left=start+12;wide=pane-24;row=136;
        if(mode==Mode.Color){color.draw(left,wide,bottom);return;}
        if(mode==Mode.Effects||mode==Mode.Composite){
            layers.draw(mode==Mode.Composite,left,wide,bottom,this::animate,this::add);
            return;
        }
        if(p==null||p.held())motion.open=false;
        if(mode==Mode.Edit&&motion.open){motion.draw(left,wide,bottom);return;}
        boolean video=p!=null&&video(p.lane()), sound=p!=null&&!p.held()&&p.source().audio();
        String title=switch(mode){
            case Media->"SOURCE BIN";case Cut->"PRECISION CUT";case Edit->"INSPECTOR";
            case Composite->"COMPOSITE";case Effects->"EFFECT STACK";case Color->"COLOR GRADE";case Audio->"CHANNEL STRIP";case Export->"DELIVERY";
        };
        ui.text(title,left+2,118,12,LILAC,true,wide-64);
        if(p!=null)ui.text(laneName(p.lane()),left+wide-40,118,13,INK,true,40);
        switch(mode){
            case Media->{
                tool("Add from library",this::add);
                tool(wasBuilding?"Cancel proxy":"Build preview proxy",wasBuilding?()->{s.player.stop();s.status="Proxy cancelled";}:
                    p!=null&&!Catalog.still(java.nio.file.Path.of(p.source().path()))&&!wasRunning?()->proxy(p):null);
                tool(s.player.useProxy?"Use originals":"Enable proxy",s.player.cached==null?null:()->{
                    s.player.useProxy=!s.player.useProxy;s.preview(false);
                });
                tool("Source details",p==null?null:()->ui.details("Source · "+clock(p.source().duration()),p.source().path()));
            }
            case Cut->{
                tool("Trim start",p==null?null:()->parts("Trim start"));
                tool("Trim end",p==null?null:()->parts("Trim end"));
                tool("Join next",p==null?null:()->parts("Join next"));
                tool("Precision edits",p==null?null:()->{
                    var names=List.of("Slip","Roll outgoing cut","Slide","Adjust start","Adjust end","Ripple delete on track");
                    ui.choose("Precision edits",names,"",value->{
                        int n=names.indexOf(value);
                        if(n==5){modify(()->s.cut().ripple(s.selected));return;}
                        ui.edit(value,"Signed frame count · negative moves earlier","1",v->
                            s.apply(s.cut().precision(s.selected,Tool.values()[n],Integer.parseInt(v))));
                    });
                });
            }
            case Edit->{
                tool("Edit segment",p==null?null:()->{
                    var opts=new ArrayList<>(List.of("Trim start","Trim end","Join next","Duplicate","Delete","Move to playhead"));
                    if(video&&sound)opts.add("Extract audio");
                    ui.choose("Edit at "+clock(s.time),opts,"",this::parts);
                });
                tool("Transform",video?()->params("Transform",SCALE,CROP,X,Y,ROTATE,ROTATION,FLIP_X,FLIP_Y):null);
                tool("Keyframes",p==null||p.held()?null:()->animate(p));
                if(p!=null&&p.held())tool("Freeze frame · fades",()->params("Timing",FADE_IN,FADE_OUT));
                else tool("Speed & fades",p==null?null:()->motion.show(p,SPEED));
            }
            case Audio->{
                tool("Level, balance & echo",sound?()->params("Mix",VOLUME,PAN,ECHO):null);
                tool("Dynamics & cleanup",sound?()->params("Dynamics",NOISE_REDUCTION,GATE,COMPRESSOR):null);
                tool("EQ & shared fades",sound?()->params("Frequency & timing",BASS,MID,TREBLE,FADE_IN,FADE_OUT):null);
                tool("Extract to A1",video&&sound?()->parts("Extract audio"):null);
            }
            case Export->{
                tool(wasRunning?"Export queue":"Configure MP4",wasRunning?this::queue:s.cut().duration()>0?this::settings:null);
                ui.text(width+"×"+height+"    /    "+fps+" FPS    /    "+rate+" Mbps",left,row+17,14,INK,true,wide);
                ui.text(codec+"    /    AAC "+audio+" kbps",left,row+49,13,SUB,false,wide);
                ui.text(hardware&&codec==MovieExport.Codec.H264&&ui.engine.settings().editorHardware?"Automatic encoder":"Software encoder",left,row+81,13,SUB,false,wide);
                row+=105;
            }
        }
        if(p!=null&&row+48<bottom){
            ui.round(left,row+7,wide,1,0,LINE);
            ui.text(java.nio.file.Path.of(p.source().path()).getFileName().toString(),left,row+24,13,INK,true,wide);
            ui.text("In  "+clock(p.footageAt(p.start()))+"    /    "+clock(p.length()),left,row+43,12,SUB,false,wide);
            if(row+89<bottom){
                ui.round(left,row+59,wide,26,5,BG);
                ui.text((p.held()?"Freeze":p.ramped()?"Speed curve":p.value(SPEED)+"% speed")+"     /     "+p.keys().size()+" keys     /     "+p.settings().size()+" edits",left+9,row+72,12,SUB,true,wide-14);
            }
        }
    }
    void draw(){
        if(ui.modal==null)s.receive();
        loadProfile();
        int w=ui.W,h=ui.H,top=h-216;
        var frame=s.player.frame;
        if(frame!=shown&&frame!=null&&!s.player.loading&&frame.time()>=s.time&&s.player.playing){
            s.time=frame.time();ruler.follow();
        }
        if(frame!=null&&frame!=shown&&wasPlaying&&!s.player.loading&&!s.player.playing&&frame.time()>s.time)s.time=frame.time();
        shown=frame;
        transport=canRetain();
        exportStrip=canRetainExport();
        if(transport)transportDuration=s.cut().duration();
        wasWriting=s.writing;wasPlaying=s.player.playing;
        wasBuilding=s.player.building;wasLoading=s.player.loading;wasRunning=s.export.running;lastStatus=s.status;
        ui.round(0,0,w,h,0,BG);
        if(full){
            picture(0,0,w,h);
            ui.button("Exit preview",w-145,18,125,34,false,()->full=false);
            ui.button(s.player.playing?"Pause":"Play",22,h-56,90,34,true,()->shortcut("Play"));
            return;
        }
        ui.iconButton("back","Back to library",18,14,ui::escape);
        ui.icon("film",60,19,22,LILAC);
        ui.text("VClip Studio",91,30,18,INK,true,116);
        if(s.inside())ui.button("‹ Parent timeline",216,13,Math.min(154,w-724),34,false,s::exitCompound);
        else ui.text((s.name==null?"Untitled":s.name)+(s.changed()?"  •":""),216,30,14,SUB,false,w-740);
        ui.button("Undo",w-497,13,76,34,false,s.history.canUndo()?()->s.undo(true):null);
        ui.button("Redo",w-414,13,76,34,false,s.history.canRedo()?()->s.undo(false):null);
        ui.button("Save",w-331,13,76,34,false,s.writing?null:()->save(false));
        ui.button("Save as",w-248,13,89,34,false,s.writing?null:()->save(true));
        var job=s.export;
        ui.button(exportStrip?"Export queue":job.running?"Queue  "+(int)(100*job.progress)+"%":"Export",w-151,13,131,34,true,
                job.running?this::queue:s.inside()?()->ui.message("Compound view","Return to the parent timeline to export the whole project."):s.cut().duration()>0?this::settings:null);
        var p=s.part();
        inspector(w,top-95,p);
        int y=top-83;
        ui.button("+ Add",20,y,79,34,false,this::add);
        ui.button("Split",105,y,72,34,false,p==null?null:()->parts("Split"));
        ui.button("Mark",183,y,73,34,false,()->shortcut("Mark"));
        ui.button("−1",272,y,48,34,false,()->shortcut("Previous"));
        ui.button(s.player.playing?"Pause":"Play",326,y,76,34,true,s.cut().duration()==0?null:()->shortcut("Play"));
        ui.button("+1",408,y,48,34,false,()->shortcut("Next"));
        if(!transport)ui.text(clock(s.time)+" / "+clock(s.cut().duration()),PlaybackClock.X,y+17,13,INK,true,w-734);
        ui.button(s.resolution+" px",w-257,y,90,34,false,()->{s.resolution=s.resolution==640?320:640;s.preview(false);});
        ui.button("Full",w-161,y,63,34,false,()->full=true);
        ui.button("−",w-92,y,34,34,false,()->ruler.zoom(false));
        ui.button("+",w-54,y,34,34,false,()->ruler.zoom(true));
        String status=job.running||!job.status.isEmpty()?job.status+job.remaining():s.status;
        if(!s.status.isEmpty()&&!job.running)status=s.status;
        boolean audible=s.cut().parts().stream().anyMatch(clip->!clip.held()&&clip.source().audio());
        ui.button(s.player.sound?"Sound on":"Sound off",20,top-43,105,32,s.player.sound,audible?()->{
            s.player.sound=!s.player.sound;
            if(s.player.playing)s.preview(true);
        }:null);
        ruler.buttons(top-43);
        nextActivity=System.nanoTime()+100_000_000L;
        if(s.voicing())status=s.voiceMeter();
        else if(s.tracking())status="Tracking mask   "+s.tracked()+"%   ·   click to cancel";
        if(!exportStrip)ui.text(status.isEmpty()?"V  Select     A  Multi     B  Blade     G  Group     Shift+G  Ungroup":status,251,top-26,13,SUB,false,w-416);
        String detail=status;
        if(s.voicing())ui.hit(251,top-42,w-416,32,"Stop microphone",s::stopVoice);
        else if(s.tracking())ui.hit(251,top-42,w-416,32,"Cancel tracking",s::cancelTracking);
        else if(exportStrip||!status.isEmpty())ui.hit(251,top-42,w-416,32,"View status",()->ui.details("Studio status",exportStrip?exportLabel():detail));
        ui.text(s.cut().fps()+" FPS timeline",w-145,top-24,13,MINT,true,128);
        if(job.running&&!exportStrip)ui.round(0,top-4,(int)(w*job.progress),4,1,MINT);
        ruler.draw(top,transport);
    }
}
