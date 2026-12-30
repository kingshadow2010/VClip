package dev.vclip.gui;

import dev.vclip.ReplayEngine;
import dev.vclip.config.Settings;
import java.util.*;
import java.util.function.*;

abstract class Preferences extends Dialogs {
    ReplayEngine engine;
    Consumer<java.nio.file.Path> openFile;
    Runnable controls;
    Settings draft;
    volatile Settings imported;
    volatile boolean edited;
    int page,x,w;
    private int row,bottom,field;

    static String label(String s){
        return switch(s){
            case "auto"->"Automatic"; case "very_low"->"Very low"; case "mic"->"Microphone";
            case "desktop"->"Game + desktop"; case "desktop_mic"->"Desktop + mic";
            default->s.substring(0,1).toUpperCase(Locale.ROOT)+s.substring(1);
        };
    }
    static String codec(String s){
        return switch(s){
            case "h264_qsv"->"Intel QSV";case "h264_nvenc"->"NVENC";case "h264_amf"->"AMD AMF";default->s;
        };
    }
    static String bytes(long n){
        if(n<0)return "Unknown";
        return n>=1L<<30?String.format(Locale.ROOT,"%.1f GiB",n/1073741824.):
                String.format(Locale.ROOT,"%.1f MiB",n/1048576.);
    }
    long memory(){
        var live=engine.live();
        return engine.snapshotBytes+(live==null?0:live.video().cfg.fixedBytes()+live.video().ring.bytes());
    }
    void apply(){
        try {
            draft.validate();
            if(draft.cleanup && (!engine.settings().cleanup || !draft.outputDirectory.equals(engine.settings().outputDirectory)
                || draft.retentionDays!=engine.settings().retentionDays || draft.maxStorageBytes!=engine.settings().maxStorageBytes)){
                confirm("Enable automatic deletion?","On save, VClip may permanently remove older, unchanged VClip files.","Enable",this::commit);
            } else commit();
        }catch(IllegalArgumentException ex){message("Check your settings",ex.getMessage());}
    }
    private void commit(){
        edited=false;
        engine.apply(draft,()->edited=true);
    }
    void preferences(){
        bottom=H-(edited||engine.applying()?77:20);
        field=Math.min(309,w*36/100);
        clip(x-2,82,w+10,bottom);
        row=83-scroll;
        switch(page){
            case 2->recording();case 3->audio();case 4->performance();case 5->storage();case 6->advanced();
        }
        clip(0,0,W,H);
        maxScroll=Math.max(0,row+scroll-bottom);
        scroll=Math.min(scroll,maxScroll);
        if(maxScroll>0){
            int range=bottom-82,bar=range*range/(range+maxScroll);
            round(W-14,82+(range-bar)*scroll/maxScroll,4,bar,2,0x454d55);
        }
    }
    private void section(String title){
        text(title,x,row+12,12,LILAC,true,w);
        int inset=length(title,12,true)+16;
        rule(x+inset,row+12,w-inset,LINE);
        row+=34;
    }
    private void line(String title,String hint,int width){
        boolean hot=mx>=x&&mx<x+w&&my>=row&&my<row+60&&modal==null;
        round(x,row,w,60,11,hot?0x21262c:CARD);
        if(hot)round(x,row+17,3,26,2,accent);
        if(length(hint,13,false)>w-width-55)
            hit(x,row,w-width-38,60,hint,()->details(title,hint));
        text(title,x+18,row+19,15,INK,true,w-width-55);
        text(hint,x+18,row+41,13,SUB,false,w-width-55);
    }
    private void action(String title,String hint,String value,Runnable task){
        line(title,hint,field);
        int left=x+w-field-15;
        boolean hot=hit(left,row+11,field,38,length(value,14,true)>field-51?value:"",task);
        round(left,row+11,field,38,8,hot?tint(FIELD,0x393f46):FIELD);
        text(value,left+14,row+30,14,hot?LILAC:INK,true,field-49);
        icon("next",left+field-29,row+23,14,SUB);
        row+=65;
    }
    private void toggle(String title,String hint,boolean state,Consumer<Boolean> update){
        line(title,hint,60);
        boolean hot=hit(x,row,w,60,"",()->{update.accept(!state);edited=true;});
        int left=x+w-63;
        round(left,row+18,45,24,12,state?(hot?blend(accent,INK,.28):accent):(hot?0x555961:0x3b4045));
        dot(left+(state?33:12),row+30,16,state?BG:INK);
        row+=65;
    }
    private void setting(String title,String hint,String value,Consumer<String> set){
        action(title,hint,value.isBlank()?"Auto-detect":value,()->edit(title,hint,value,s->{set.accept(s);edited=true;}));
    }
    private void number(String title,String hint,int value,IntConsumer set){
        setting(title,hint,""+value,s->set.accept(Integer.parseInt(s)));
    }
    private void options(String title,String hint,String value,Consumer<String> set,String... choices){
        var list=Arrays.stream(choices).map(Preferences::label).toList();
        action(title,hint,label(value),()->choose(title,list,label(value),s->{set.accept(choices[list.indexOf(s)]);edited=true;}));
    }
    private void info(String title,String value){
        line(title,value,0);
        if(length(value,13,false)>w-55)hit(x,row,w,60,"Read details",()->details(title,value));
        row+=65;
    }
    private void encoder(){
        options("Video encoder","Hardware falls back to software if no probe passes",draft.encoderType,s->draft.encoderType=s,"auto","hardware","software");
    }
    void durationMenu(){
        choose("Clip duration",
            List.of("5 s","10 s","15 s","30 s","45 s","60 s","90 s","120 s","Custom"),draft.clipDurationSeconds+" s",s->{
                if(s.equals("Custom"))edit("Custom duration","Seconds · 1 to 300",""+draft.clipDurationSeconds,v->{draft.clipDurationSeconds=Integer.parseInt(v);edited=true;});
                else {draft.clipDurationSeconds=Integer.parseInt(s.split(" ")[0]);edited=true;}
            });
    }
    void sourceMenu(){
        String desktop="Desktop · primary monitor";
        choose("Capture source",List.of("Minecraft only",desktop),draft.desktopCapture?desktop:"Minecraft only",s->{
            boolean enabled=s.equals(desktop);
            if(enabled==draft.desktopCapture)return;
            if(!enabled){draft.desktopCapture=false;edited=true;return;}
            if(!System.getProperty("os.name").startsWith("Windows")){
                message("Desktop capture requires Windows","Minecraft capture remains selected.");
                return;
            }
            confirm("Capture the entire primary display?",
                    "Includes other apps and notifications while in a world, even after Alt+Tab.",
                    "This session",()->{draft.desktopCapture=true;edited=true;});
        });
    }
    private void recording(){
        int left=x+w-208;
        boolean hover=hit(left,row,208,28,"Choose capture source for this session",this::sourceMenu);
        text("INSTANT REPLAY",x,row+13,12,LILAC,true,w-230);
        round(left,row,208,28,7,hover?0x3a3a40:FIELD);
        icon("monitor",left+10,row+6,16,draft.desktopCapture?accent:INK);
        text(draft.desktopCapture?"Desktop · primary":"Minecraft only",left+35,row+14,13,INK,true,142);
        icon("down",left+180,row+6,16,SUB);
        row+=34;
        toggle("Replay buffer","Start automatically when you enter a world",draft.recordingEnabled,b->draft.recordingEnabled=b);
        String duration=draft.clipDurationSeconds+" seconds";
        action("Clip duration","Save up to 300 seconds of recent gameplay",duration,this::durationMenu);
        options("Resolution",draft.width()+" × "+draft.height()+" pixels · preserve aspect ratio",draft.resolution,s->draft.resolution=s,
            "480p","720p","1080p","1440p","custom");
        if(draft.resolution.equals("custom")){
            number("Width","Even value · 160 to 3840 px",draft.customWidth,i->draft.customWidth=i);
            number("Height","Even value · 90 to 2160 px",draft.customHeight,i->draft.customHeight=i);
        }
        options("Frame rate",draft.fps==120?"720p max · slower capture held slots frames":"Target frames per second",""+draft.fps,s->draft.fps=Integer.parseInt(s),"24","30","48","60","120");
        options("Video quality","Select Custom to enter a bitrate",draft.quality,s->draft.quality=s,
            "very_low","low","medium","high","ultra","custom");
        setting("Bitrate in Mbps","0.5 to 100 · editing switches to Custom",Double.toString(draft.kbps()/1000.),s->{draft.bitrateMbps=Double.parseDouble(s);draft.quality="custom";});
        encoder();
        toggle("Reset timer after save","Start the next clip where the saved clip ended",draft.resetAfterSave,b->draft.resetAfterSave=b);
        info("Estimated size per clip",bytes(draft.estimate())+" at target bitrate"+(draft.videoBudget()<draft.estimate()?"   ·   Increase buffer memory to reduce truncation":"   ·   Actual size varies by scene"));
    }
    private void microphone(){
        String name="Microphone input";
        String value=draft.microphone;
        action(name,"48 kHz mono recording device",
            value.isEmpty()?"System default":value,()->{
                List<String> choices=new ArrayList<>(engine.library.devices);
                choices.addFirst("System default");
                choose(name,choices,value,s->{
                    draft.microphone=s.equals("System default")?"":s;
                    edited=true;
                });
            });
    }
    private void audio(){
        section("AUDIO SOURCES");
        options("Audio capture",draft.mic()?"Microphone enabled":"Microphone off",draft.audioMode,s->draft.audioMode=s,
            System.getProperty("os.name").startsWith("Windows") ? new String[]{"off","desktop","mic","desktop_mic"} : new String[]{"off","mic"});
        if(draft.game())number("Desktop volume","Windows default output · 0 to 200%",draft.gameGain,i->draft.gameGain=i);
        if(draft.mic()){
            microphone();
            number("Microphone volume","Gain · 0 to 200%",draft.micGain,i->draft.micGain=i);
            action("Available devices",engine.library.devices.size()+" compatible inputs detected","Refresh devices",engine.library::inputs);
        }
        if(draft.game())info("Windows playback","Includes Minecraft, other apps and any mic monitoring played through the default output.");
        var live=engine.live();
        info("Active inputs",engine.audioError().isBlank()?(live==null?0:live.audio().active())+" recording   ·   Audio is mixed to mono AAC when available":engine.audioError());
        if(draft.audioMode.equals("off")){
            row+=20;
            section("QUICK SETUP");
            int half=(w-14)/2;
            boolean windows=System.getProperty("os.name").startsWith("Windows");
            if(windows)sourceCard(x,half,"monitor","desktop","Record Windows playback, including any mic monitoring.");
            sourceCard(windows?x+half+14:x,windows?w-half-14:w,"mic","mic","Capture your voice without desktop sound.");
            row+=122;
            if(windows){
                sourceCard(x,w,"Audio","desktop_mic","Mix Windows playback with a microphone. Set each volume separately before applying.");
                row+=122;
            }
        }
    }

    private void sourceCard(int left,int width,String icon,String mode,String hint){
        boolean hot=hit(left,row,width,108,length(hint,13,false)>width-36?hint:"",()->{draft.audioMode=mode;edited=true;});
        round(left,row,width,108,13,hot?tint(CARD,FIELD):CARD);
        round(left+18,row+17,38,38,11,blend(CARD,accent,hot?.19:.09));
        icon(icon,left+27,row+26,20,accent);
        text(label(mode),left+70,row+36,17,INK,true,width-125);
        icon("next",left+width-40,row+27,18,hot?accent:SUB);
        text(hint,left+18,row+78,13,SUB,false,width-36);
    }

    private void performance(){
        section("CAPTURE & ENCODING");
        number("Buffer memory in MiB","32 to 1024 · live video, audio and readback buffers",draft.memoryMiB,i->draft.memoryMiB=i);
        number("Software threads","1 to 8 · limits libx264 parallelism",draft.threads,i->draft.threads=i);
        encoder();
        row+=14;section("STUDIO  /  VIDEO EDITOR");
        toggle("Record with Studio open","Include the dashboard, editors and dialogs in replay footage",draft.recordEditor,b->draft.recordEditor=b);
        toggle("Idle suspension","Stop refreshing an unchanged editor",draft.editorSuspend,b->draft.editorSuspend=b);
        number("Preview size","Longest edge in pixels · even values from 240 to 1280",draft.previewEdge,i->draft.previewEdge=i);
        number("Preview frame rate","8 to 30 FPS · does not change delivery",draft.previewRate,i->draft.previewRate=i);
        number("Proxy cache in MiB","32 to 2048 · one temporary proxy per project",draft.proxyMiB,i->draft.proxyMiB=i);
        number("Proxy quality","CRF 14 to 32 · lower means higher quality",draft.proxyCrf,i->draft.proxyCrf=i);
        number("Inputs per batch","2 to 32 · maximum sources per FFmpeg graph",draft.editorInputs,i->draft.editorInputs=i);
        number("Export threads","1 to 4 · per software encoder",draft.editorThreads,i->draft.editorThreads=i);
        toggle("Background priority","Windows and Linux · lower priority for export and proxy jobs",draft.editorBackground,b->draft.editorBackground=b);
        toggle("Hardware export","Allow automatic H.264 acceleration with software fallback",draft.editorHardware,b->draft.editorHardware=b);
        row+=14;section("LIVE DIAGNOSTICS");
        var live=engine.live();
        info("Estimated replay allocation",bytes(memory())+" including held snapshots   ·   Excludes driver, process and UI memory");
        info("Frame pacing",live==null?engine.status():live.video().ring.recentFps()+" FPS   /   "+live.video().submitted()+" sent   ·   "+live.video().ring.count()+" encoded   ·   "+
            live.video().held()+" held   ·   "+live.video().frames.dropped.sum()+" dropped");
        info("Encoder", (live==null?"Idle":codec(live.video().codec))+"   ·   "+(engine.lastSaveMs>0?"Last save took "+engine.lastSaveMs+" ms":"No saves this session"));
        info("Frame source",engine.settings().desktopCapture?"Desktop · primary monitor":engine.windowMode()?"Windows Graphics Capture":"OpenGL · asynchronous readback");
    }
    private void storage(){
        section("CLIP STORAGE");
        var index=engine.library.index;
        action("Current folder",bytes(index.used())+" used   ·   "+bytes(index.free())+" free","Open folder",()->openFile.accept(index.folder()));
        setting("Output folder","Absolute path or relative to the game directory",draft.outputDirectory,s->draft.outputDirectory=s);
        setting("Filename format","Use {date} and {time} · .mp4 is added automatically",draft.filename,s->draft.filename=s);
        setting("Storage limit in GiB","0 means unlimited · counts all MP4s in this folder",Double.toString(draft.maxStorageBytes/1073741824.),s->{
            double v=Double.parseDouble(s);
            if(!Double.isFinite(v)||v<0||v>8e9 || (v>0 && v<.001))throw new IllegalArgumentException("Use 0 or a number from 0.001 to 8000000000");
            draft.maxStorageBytes=Math.round(v*1073741824.);
        });
        number("Retention in days","0 keeps clips indefinitely unless over quota",draft.retentionDays,i->draft.retentionDays=i);
        toggle("Automatic cleanup","Delete eligible VClip files oldest first on save",draft.cleanup,b->draft.cleanup=b);
        info("Protected by default","With cleanup off, a full quota prevents new saves. Manually added files are excluded from cleanup.");
        row+=14;
        section("SCREENSHOTS & EXPORTS");
        setting("Screenshot folder","Relative to this instance or an absolute path",draft.screenshotDirectory,s->draft.screenshotDirectory=s);
        options("Screenshot format","PNG is lossless",draft.shotFormat,s->draft.shotFormat=s,"png","jpeg");
        number("Longest edge","0 keeps native size · 320 to 8192 pixels, never upscale",draft.shotEdge,i->draft.shotEdge=i);
        number("JPEG quality","1 to 100 · applies to JPEG output",draft.jpegQuality,i->draft.jpegQuality=i);
        setting("Export folder","Edited copies are stored separately",draft.exportDirectory,s->draft.exportDirectory=s);
    }
    private void advanced(){
        section("HUD & CONTROLS");
        toggle("Replay indicator","Show buffered seconds in the top right",draft.showHudIndicator,b->draft.showHudIndicator=b);
        toggle("Notifications","Show saves, failures and storage warnings in game",draft.showNotifications,b->draft.showNotifications=b);
        number("Notification duration","Seconds · 1 to 30",draft.noticeSeconds,i->draft.noticeSeconds=i);
        action("Keyboard shortcuts","Change bindings or resolve conflicts","Minecraft Controls",controls);
        row+=14;section("ADVANCED");
        setting("FFmpeg executable","Absolute path · clear for auto-detection",draft.ffmpeg,s->draft.ffmpeg=s);
        action("Restart capture","Clears the current buffer and probes encoders again","Retry",engine::retry);
        info("Capture status",engine.status()+"   ·   "+engine.diagnostics());
        toggle("Verbose logging","Include encoder probe details in the game log",draft.verbose,b->draft.verbose=b);
        action("Export saved settings","Write config/vclip-transfer.json","Export",()->confirm("Export settings?","Replace config/vclip-transfer.json with the applied configuration.","Export",()->engine.transfer(true,s->{})));
        action("Import settings","Audio and cleanup stay off · FFmpeg path is preserved","Import draft",()->engine.transfer(false,s->imported=s));
    }
}
