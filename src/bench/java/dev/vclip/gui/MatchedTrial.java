package dev.vclip.gui;

import dev.vclip.*;
import static dev.vclip.edit.Cut.Param.*;
import dev.vclip.edit.Cut.Curve;
import dev.vclip.keybind.Keys;
import dev.vclip.storage.Storage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import org.lwjgl.glfw.GLFW;

/** Isolated world only. No desktop or microphone capture. */
public final class MatchedTrial implements FrameTrial.Scenario {
    private static final int TARGET = Integer.parseInt(System.getProperty("vclip.trialFps", "30"));
    private static void configure(ReplayEngine engine, boolean enabled) {
        if (TARGET != 30 && TARGET != 60) throw new IllegalArgumentException("Expected a 30 or 60 FPS trial");
        Benchmark.configure(engine, enabled, TARGET, 30);
    }
    private Studio ui;
    private Storage.Entry clip;
    private int stage;
    private double since;
    private ReplayEngine.Live recording;
    private long sent,encoded,held,dropped,lastCheck,latency;
    private int maxDepth;
    private int scaleBefore, layoutIndex;
    private final PhotoTrial photo=new PhotoTrial();
    private static final int[][] LAYOUTS={
        {960,600,1}, {1280,720,2}, {1366,768,3}, {1920,1080,2}, {2560,1440,4}
    };
    private void layout(Minecraft mc) {
        int[] spec=LAYOUTS[layoutIndex];
        GLFW.glfwSetWindowSize(mc.getWindow().handle(),spec[0],spec[1]);
        mc.options.guiScale().set(spec[2]);
        mc.resizeDisplay();
    }
    // Exercise Minecraft's binding lookup and the normal end-tick consumer. This is
    // isolated to this game process and does not simulate OS keyboard input.
    private static void bind(int key) {
        net.minecraft.client.KeyMapping.click(com.mojang.blaze3d.platform.InputConstants.Type.KEYSYM.getOrCreate(key));
    }
    private void open(Minecraft mc){
        Dashboard screen=new Dashboard(VClip.engine(),Keys.register());
        mc.setScreen(screen);
        readStudio(screen);
    }
    private void readStudio(Dashboard screen){
        try{
            var field=Dashboard.class.getDeclaredField("ui");
            field.setAccessible(true);
            ui=(Studio)field.get(screen);
        }catch(ReflectiveOperationException error){throw new IllegalStateException(error);}
    }
    private void edit(){
        ui.editMovie(clip);
        ui.dirty=true;
        if(ui.movie==null)throw new IllegalStateException("No editor");
    }
    private void export(){
        var s=ui.movie.s;
        if(s.time<dev.vclip.edit.Cut.SECOND)throw new IllegalStateException("Preview stalled: "+s.status);
        s.player.stop();
        var lib=ui.engine.library;
        s.export.start(s.tools,lib.media,s.cut(),s.cut().output(),lib.exports(ui.engine.settings()),
            "MatchedTrial",p->System.out.println("TRIAL_OUTPUT "+p.getFileName()));
    }
    private void mark(){
        var v=recording.video();
        lastCheck=System.nanoTime();
        encoded=v.ring.count();
        sent=v.submitted();
        held=v.held();
        dropped=v.frames.dropped.sum();
        latency=v.latencyNs();
        maxDepth=v.frames.depth();
    }
    private void check(String stage){
        if(recording!=VClip.engine().live())
            throw new IllegalStateException("Replay session changed during "+stage+": "+VClip.engine().status());
        if(recording.video().submitted()<=sent)
            throw new IllegalStateException("No frame submitted during "+stage+": "+VClip.engine().status());
        var v=recording.video();
        if (v.cfg.fps != TARGET || v.cfg.width() != 1280 || v.cfg.height() != 720 || v.cfg.clipDurationSeconds != 30)
            throw new IllegalStateException("Unexpected capture settings for " + stage + ": " +
                    v.cfg.width() + "x" + v.cfg.height() + " at " + v.cfg.fps + " FPS for " + v.cfg.clipDurationSeconds + " seconds");
        long now=System.nanoTime(),count=v.ring.count(),ns=v.latencyNs();
        if(count<=encoded)throw new IllegalStateException("No encoded frames during "+stage);
        System.out.printf(java.util.Locale.ROOT,"CAPTURE_WINDOW %s %.2f %d %d %.2f %d %s %d %d %d%n",
                v.codec,(count-encoded)*1e9/(now-lastCheck),v.held()-held,v.frames.dropped.sum()-dropped,
                (ns-latency)/1e6/(count-encoded),maxDepth,stage,v.cfg.fps,count-encoded,now-lastCheck);
        System.out.printf("TRIAL_CAPTURE %d %d %d %d%n",sent,v.ring.count(),v.held(),v.frames.dropped.sum());
    }
    private void shot(Minecraft mc){
        Screenshot.grab(mc.gameDirectory,(stage==36?"home-":"phase2-")+mc.getWindow().getWidth()+"-"+System.currentTimeMillis()+".png",
            mc.getMainRenderTarget(),1,msg->System.out.println("TRIAL_SHOT "+msg.getString()));
    }
    public String step(Minecraft mc,double t){
        var engine=VClip.engine();
        var lib=engine.library;
        if(recording!=null)maxDepth=Math.max(maxDepth,recording.video().frames.depth());
        double elapsed=t-since;
        if(t>600)throw new IllegalStateException("Timeout stage "+stage);
        if(mc.screen instanceof Dashboard screen&&!screen.ready()){
            return stage==3?"dashboard":stage==44?"live-dashboard":"switch";
        }
        switch(stage){
            case 0->{
                if (Boolean.getBoolean("vclip.checkReadback")) dev.vclip.capture.ReadbackTrial.verify(TARGET);
                configure(engine,false);
                stage++;
            }
            case 1->{if(t<0)return "warm";stage++;
                if(Boolean.getBoolean("vclip.studioShots")){open(mc);stage=3;}}
            case 2->{if(t<14)return "idle";open(mc);stage++;}
            case 3->{
                boolean photos=Boolean.getBoolean("vclip.studioShots");
                if(photos&&t<6){
                    for(var file:lib.media)if(file.name().startsWith("VClip-"))lib.detail(file);
                    return "dashboard";
                }
                if(clip==null)clip=lib.media.stream().filter(e->e.name().startsWith("VClip-")&&
                    lib.detail(e)!=null&&lib.detail(e).info()!=null&&lib.detail(e).info().duration()>=(photos?3:29))
                    .min(java.util.Comparator.comparingDouble(e->photos?Math.abs(lib.detail(e).info().duration()-5):0)).orElse(null);
                if((!Boolean.getBoolean("vclip.studioShots")&&t<28)||clip==null)return "dashboard";
                if(Boolean.getBoolean("vclip.capturePass")){
                    mc.setScreen(null);configure(engine,true);stage=7;since=t;
                }else{edit();stage++;since=t;}
            }
            case 4->{
                if(Boolean.getBoolean("vclip.studioShots")){
                    if(elapsed<4||ui.movie.s.player.frame==null)return "loading";
                    var s=ui.movie.s;
                    var overlay=s.part().place(1,0).adjust(SCALE,81).adjust(MASK,2)
                        .adjust(MASK_W,92).adjust(MASK_H,90).adjust(FEATHER,16)
                        .adjust(BACKDROP,12).adjust(SATURATION,136).adjust(VOLUME,0);
                    s.selected=1;
                    s.apply(s.cut().replace(-1,overlay));
                    ui.click(16+(ui.W-32)/8*4+45,74);stage=16;since=t;return "screens";
                }
                if(elapsed<14)return "paused";
                if(ui.movie.s.player.frame==null)throw new IllegalStateException(ui.movie.s.status);
                ui.movieKey("Play");stage++;since=t;
            }
            case 5->{if(elapsed<14)return "preview";export();stage++;}
            case 6,10->{
                var job=ui.movie.s.export;
                if(job.running)return stage==6?"export":"capture-export";
                if(job.progress!=1)throw new IllegalStateException(job.status);
                if(stage==6){
                    mc.setScreen(null);
                    configure(engine,true);
                }else{
                    check("capture-export");engine.save();
                }
                stage++;since=t;
            }
            case 7->{
                if(engine.live()==null||elapsed<8)return "starting";
                recording=engine.live();mark();since=t;stage++;
            }
            case 8->{
                if(elapsed<14)return "capture";
                check("capture");engine.toggleTake();mark();since=t;stage=42;
            }
            case 42->{
                if(engine.take()==null)throw new IllegalStateException("Manual recording failed");
                if(elapsed<17)return "manual";
                check("manual");engine.toggleTake();since=t;stage=43;
            }
            case 43->{
                if(engine.take()!=null)return "finalizing";
                System.out.println("TAKE_RESULT "+engine.notice().text());
                if(!engine.notice().text().startsWith("Recording saved"))throw new IllegalStateException(engine.notice().text());
                open(mc);mark();since=t;stage=44;
            }
            case 44->{
                if(elapsed<7)return "live-dashboard";
                check("live-dashboard");shot(mc);edit();ui.movieKey("Play");mark();since=t;stage=9;
            }
            case 9->{
                if(elapsed<14)return "capture-preview";
                check("capture-preview");
                System.out.println("TRIAL_TRANSPORT "+ui.movie.transport+" "+ui.movie.s.time+" "+ui.movie.ruler.playhead());
                if(ui.movie.s.time<dev.vclip.edit.Cut.SECOND)
                    throw new IllegalStateException("Preview stalled: "+ui.movie.s.status);
                shot(mc);
                if(Boolean.getBoolean("vclip.capturePass")){
                    ui.movie.s.player.stop();
                    engine.save();stage=11;since=t;
                }else{mark();export();stage++;}
            }
            case 11->{
                if(engine.saving()||elapsed<2)return "saving";
                String saved=engine.notice().text();
                if(!saved.startsWith("Clip saved"))throw new IllegalStateException("Replay save failed: "+saved);
                System.out.println("TRIAL_AUTO "+saved);
                shot(mc);since=t;stage++;
            }
            case 12->{
                if(elapsed<1)return "screens";
                GLFW.glfwSetWindowSize(mc.getWindow().handle(),1920,1080);since=t;stage++;
            }
            case 13->{if(elapsed<3)return "screens";shot(mc);stage++;since=t;}
            case 14->{
                if(!Boolean.getBoolean("vclip.studioShots")){stage++;break;}
                if(elapsed<1)return "screens";
                ui.click(16+(ui.W-32)/8*3+50,74);
                var s=ui.movie.s;
                s.apply(s.cut().replace(s.selected,s.part().adjust(GLOW,32).adjust(RGB_SHIFT,2)));
                stage=18;since=t;
            }
            case 15->{
                if(elapsed<2||ui.movie.s.player.loading)return "screens";
                shot(mc);since=t;stage=Boolean.getBoolean("vclip.studioShots")?19:32;
            }
            case 16->{
                if(elapsed<1||ui.movie.s.player.loading)return "screens";
                ui.click(84,244);stage++;since=t;
            }
            case 17->{
                if(elapsed<1)return "screens";
                shot(mc);stage=12;since=t;
            }
            case 18->{
                if(elapsed<1)return "screens";
                ui.click(92,204);stage=15;since=t;
            }
            case 19->{
                if(elapsed<1)return "screens";
                ui.click(16+(ui.W-32)/8*2+50,74);
                var s=ui.movie.s;
                s.apply(s.cut().replace(s.selected,s.part().ramp(200,50,200)));
                s.seek(s.part().length()/2);
                stage=20;since=t;
            }
            case 20->{
                if(elapsed<1||ui.movie.s.player.loading)return "screens";
                ui.click(ui.W-145,254);stage=21;since=t;
            }
            case 21->{
                if(elapsed<1)return "screens";
                shot(mc);since=t;stage=22;
            }
            case 22->{
                if(elapsed<1)return "screens";
                var s=ui.movie.s;
                var p=s.part();
                var next=p.adjust(MASK,1).adjust(FEATHER,0).adjust(BACKDROP,4)
                        .adjust(GLOW,0).adjust(RGB_SHIFT,0)
                        .key(SCALE,0,47,Curve.Bezier).key(SCALE,p.end(),91,Curve.Linear)
                        .key(ROTATION,0,-135,Curve.Bezier).key(ROTATION,p.end(),105,Curve.Linear)
                        .key(SATURATION,0,60,Curve.Linear).key(SATURATION,p.end(),175,Curve.Linear);
                s.apply(s.cut().replace(s.selected,next));
                ui.click(ui.W-120,121);stage=23;since=t;
            }
            case 23->{
                if(elapsed<1||ui.movie.s.player.loading)return "screens";
                if(ui.modal==null)throw new IllegalStateException("Animation menu failed");
                ui.click(ui.W/2,ui.H/2+19);stage=24;since=t;
            }
            case 24->{
                if(elapsed<1||ui.movie.s.player.loading)return "screens";
                shot(mc);since=t;stage=25;
            }
            case 25->{
                if(elapsed<1)return "screens";
                ui.click(16+(ui.W-32)/8*4+45,74);stage++;since=t;
            }
            case 26->{
                if(elapsed<1)return "screens";
                ui.click(92,155);stage++;since=t;
            }
            case 27->{
                if(elapsed<1)return "screens";
                ui.click(ui.W-130,159);stage++;since=t;
            }
            case 28->{
                if(elapsed<1)return "screens";
                shot(mc);since=t;stage++;
            }
            case 29->{
                if(elapsed<1)return "screens";
                ui.click(ui.W-120,ui.H-331);stage++;since=t;
            }
            case 30->{
                if(elapsed<1)return "screens";
                if(ui.modal==null)throw new IllegalStateException("Missing timing menu");
                ui.click(ui.W/2,ui.H/2+105);
                var s=ui.movie.s;
                if(!s.part().reversed())throw new IllegalStateException("Reverse playback selection failed");
                s.seek(s.part().length()/4);stage++;since=t;
            }
            case 31->{
                if(elapsed<2||ui.movie.s.player.loading)return "screens";
                if(ui.movie.s.player.frame==null)throw new IllegalStateException(ui.movie.s.status);
                shot(mc);since=t;stage++;
            }
            case 32->{
                if(elapsed<2)return "screens";
                mc.setScreen(null);
                if(Boolean.getBoolean("vclip.studioShots"))return "end";
                scaleBefore=mc.options.guiScale().get();
                layout(mc);
                stage++;since=t;
            }
            case 33->{
                if(elapsed<2)return "switch";
                bind(GLFW.GLFW_KEY_F9);
                stage++;since=t;
            }
            case 34,35->{
                String notice=engine.notice().text();
                if(!notice.startsWith(stage==34?"Screenshot saved":"Clip saved")){
                    if(elapsed>25)throw new IllegalStateException("Binding failed, stage "+stage+" : "+notice);
                    return "binding";
                }
                System.out.println("TRIAL_BIND "+notice);
                if(stage==34)photo.notice=notice;
                bind(stage==34?GLFW.GLFW_KEY_F8:GLFW.GLFW_KEY_F7);
                stage++;since=t;
            }
            case 36->{
                if(!(mc.screen instanceof Dashboard)){
                    if(elapsed>10)throw new IllegalStateException("F7 did not open Studio");
                    return "binding";
                }
                if(elapsed<3)return "layout";
                var win=mc.getWindow();
                System.out.printf("TRIAL_HOME %d %d scale %s%n",win.getWidth(),win.getHeight(),win.getGuiScale());
                shot(mc);since=t;stage++;
            }
            case 37->{
                if(elapsed<1)return "layout";
                if(++layoutIndex>=LAYOUTS.length){
                    readStudio((Dashboard)mc.screen);
                    stage=38;since=t;
                    return "screens";
                }
                layout(mc);stage=36;since=t;
            }
            case 38->{
                if(elapsed>60)throw new IllegalStateException("Screenshot workflow timeout at "+photo.step);
                if(!photo.advance(ui,t))return "screens";
                shot(mc);
                stage++;since=t;
            }
            case 39->{
                if(elapsed<1)return "screens";
                mc.setScreen(null);
                mc.options.guiScale().set(scaleBefore);
                mc.resizeDisplay();
                return "end";
            }
            default->throw new IllegalStateException("Unknown trial stage "+stage);
        }
        return "switch";
    }
}
