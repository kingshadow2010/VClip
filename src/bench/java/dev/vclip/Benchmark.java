package dev.vclip;

import dev.vclip.keybind.Keys;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.*;
import net.minecraft.client.input.*;
import dev.vclip.gui.Dashboard;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.*;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import java.lang.management.ManagementFactory;
import java.nio.file.*;
import java.util.*;

public final class Benchmark implements ClientModInitializer {
    private final FrameIntervals intervals = new FrameIntervals();

    // Sample HUD callback spacing, including slow frames. Skip the interval that
    // crosses a stage boundary. A slow page change inside Studio stays in the data.
    private static final class FrameIntervals {
        private final long[] nanos = new long[16384];
        private int stage = -1;
        private int count;
        private long last;

        void frame(int current) {
            long now = System.nanoTime();
            if (stage != current) {
                report();
                stage = current;
            } else {
                if (count == nanos.length) throw new IllegalStateException("Benchmark stage overran its sample budget");
                nanos[count++] = now - last;
            }
            last = now;
        }

        private double percentile(double fraction) {
            return nanos[(int) Math.ceil(count * fraction) - 1] / 1e6;
        }

        void report() {
            if (count == 0) return;
            Arrays.sort(nanos, 0, count);
            int tail = (count + 99) / 100;
            long slowest = 0;
            for (int i = count - tail; i < count; i++) slowest += nanos[i];
            System.out.printf(Locale.ROOT,
                "VCLIP_TIMING stage=%d n=%d p50_ms=%.3f p95_ms=%.3f p99_ms=%.3f worst_ms=%.3f low1_fps=%.2f%n",
                stage, count, percentile(.50), percentile(.95), percentile(.99), percentile(1), tail * 1e9 / slowest);
            count = 0;
        }
    }

    private boolean started;
    private long joined, last;
    private int stage;
    private int page;
    private long savingSince;
    private int frames;
    private long nextPage;
    private Process screenshot;
    private long screenshotDeadline;
    private static final String WORLD="VClip-benchmark";
    private final com.sun.management.OperatingSystemMXBean os=(com.sun.management.OperatingSystemMXBean)
        ManagementFactory.getOperatingSystemMXBean();
    public void onInitializeClient() {
        if(Boolean.getBoolean("vclip.matched")){
            new FrameTrial(new dev.vclip.gui.MatchedTrial()).onInitializeClient();
            return;
        }
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
        net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry.addLast(
            net.minecraft.resources.Identifier.fromNamespaceAndPath("vclip","sample"),(g,delta)->{
                if (joined != 0 && Boolean.getBoolean("vclip.softwareBench")) {
                    // Separate Home startup, idle Home, and navigation with screenshot I/O.
                    double seconds = (System.nanoTime() - joined) / 1e9;
                    intervals.frame(stage == 6 ? (seconds < 89 ? 60 : seconds < 101 ? 61 : 62) : stage);
                }
                if(VClip.engine().saving()){
                    if(savingSince==0) savingSince=System.nanoTime();
                    frames++;
                }else if(savingSince!=0){
                    long elapsed=System.nanoTime()-savingSince;
                    System.out.printf(Locale.ROOT,"VCLIP_DURING_SAVE %d frames in %.3fs = %.1f FPS%n",frames,elapsed/1e9,frames*1e9/elapsed);
                    savingSince=0;frames=0;
                }
            });
    }
    private void tick(Minecraft mc) {
        if (!started && mc.screen instanceof TitleScreen && mc.getOverlay()==null) {
            if (!Path.of("").toAbsolutePath().endsWith(Path.of("run","bench"))) throw new IllegalStateException("Wrong benchmark folder");
            started=true;
            Keys bindings=Keys.register();
            if (bindings!=Keys.register() || Arrays.stream(mc.options.keyMappings).filter(k->k.getName().startsWith("key.vclip.")).count()!=5)
                throw new IllegalStateException("Key registration failed");
            if(Keys.conflict(mc,bindings.open) || Keys.conflict(mc,bindings.save) || Keys.conflict(mc,bindings.shot))throw new IllegalStateException("Default conflict");
            var previous=KeyBindingHelper.getBoundKeyOf(bindings.save);
            bindings.save.setKey(KeyBindingHelper.getBoundKeyOf(bindings.open));
            if(!Keys.conflict(mc,bindings.open))throw new IllegalStateException("Conflict missed");
            bindings.save.setKey(previous);
            KeyMapping.resetMapping();
            System.out.println("VCLIP_KEYS "+bindings.save.saveString()+" conflict="+Keys.conflict(mc,bindings.save));
            mc.options.pauseOnLostFocus=false;
            mc.options.enableVsync().set(false);
            mc.options.framerateLimit().set(Boolean.getBoolean("vclip.fastBench")?240:120);
            mc.options.renderDistance().set(4);
            mc.options.simulationDistance().set(5);
            var flow=mc.createWorldOpenFlows();
            if(Files.exists(Path.of("saves",WORLD,"level.dat"))) flow.openWorld(WORLD,mc::stop);
            else {
                var data=WorldDataConfiguration.DEFAULT;
                flow.createFreshLevel(WORLD,new LevelSettings(WORLD,GameType.CREATIVE,false,Difficulty.PEACEFUL,
                        true,new GameRules(data.enabledFeatures()),data),
                        new WorldOptions(1234567L,false,false),WorldPresets::createNormalWorldDimensions,mc.screen);
            }
        }
        if(mc.player==null || mc.level==null || mc.getOverlay()!=null) return;
        mc.setWindowActive(true);
        mc.getFramerateLimitTracker().onInputReceived();
        if(mc.screen instanceof net.minecraft.client.gui.screens.PauseScreen && stage<6) mc.setScreen(null);
        if(mc.screen!=null && stage<6) return;
        var engine=VClip.engine();
        long now=System.nanoTime();
        if(joined==0){joined=now+15_000_000_000L; configure(engine,Boolean.getBoolean("vclip.uiBench"),30);}
        double t=(now-joined)/1e9;
        if (Boolean.getBoolean("vclip.uiBench") && stage==0 && t>2) {
            if(engine.live()==null||engine.live().video().ring.count()==0)
                throw new IllegalStateException("No replay frames before dashboard test: "+engine.status());
            click(Keys.register().save);
            stage=4;
        }
        if (Boolean.getBoolean("vclip.uiBench") && stage==4 && t>9 && !engine.saving()) {
            click(Keys.register().shot);
            stage=5;
            joined=now-86_000_000_000L;
        }
        if ((t<0 || t>12) && stage<6) mc.player.setYRot((float)(t*29));
        if(now-last>1_000_000_000L) {
            last=now;
            var live=engine.live();
            System.out.printf(Locale.ROOT,"VCLIP_SAMPLE %d %.2f %d %.2f %d %d %d %d %d %d %s %s %s %s%n",
                stage,t,mc.getFps(),os.getProcessCpuLoad()*100,(Runtime.getRuntime().totalMemory()-Runtime.getRuntime().freeMemory())>>20,
                live==null?0:live.video().submitted(),live==null?0:live.video().ring.count(),
                live==null?0:live.video().held(),live==null?0:live.video().frames.dropped.sum(),
                live==null?0:live.video().ring.bytes(),engine.saving(),java.time.LocalTime.now().withNano(0),
                mc.getFramerateLimitTracker().getThrottleReason(),engine.status());
        }
        if(Boolean.getBoolean("vclip.editorBench")){
            if(t>100)throw new IllegalStateException("Editor benchmark timed out");
            if(stage==0&&t>8){click(Keys.register().open);stage=6;}
            if(mc.screen instanceof Dashboard d&&t>11)
                stage=dev.vclip.gui.EditorTrial.step(mc,d,t,stage);
            if(stage==10&&t>45)mc.stop();
            return;
        }
        if(Boolean.getBoolean("vclip.fastBench")) {
            mc.player.setYRot((float)(t*35));
            switch(stage) {
                case 0 -> {if(t>0){configure(engine,true,60);stage++;}}
                case 1 -> {if(t>25){click(Keys.register().save);stage++;}}
                case 2 -> {if(t>30 && !engine.saving()){configure(engine,true,120);stage++;}}
                case 3 -> {if(t>55){click(Keys.register().save);stage++;}}
                case 4 -> {if(t>60 && !engine.saving()){stage++;mc.stop();}}
            }
            return;
        }
        switch(stage) {
            case 0 -> {if(t>12) {click(Keys.register().shot);stage++;}}
            case 1 -> {if(t>19) {stage++;configure(engine,true,30);}}
            case 2 -> {if(t>57) {stage++;click(Keys.register().save);}}
            case 3 -> {if(t>62 && !engine.saving()) {stage++;configure(engine,true,60);}}
            case 4 -> {if(t>80) {stage++;click(Keys.register().save);}}
            case 5 -> {if(t>85 && !engine.saving()) {stage++;click(Keys.register().open);}}
            case 6 -> {
                if(t>(Boolean.getBoolean("vclip.softwareBench") ? 101 : 89) && now>nextPage){
                    if(!(mc.screen instanceof Dashboard d)) throw new IllegalStateException("Dashboard failed");
                    if (screenshot!=null) {
                        if (screenshot.isAlive()) {
                            if (now<screenshotDeadline) return;
                            screenshot.destroyForcibly();
                            throw new IllegalStateException("Dashboard capture timed out on page "+page);
                        }
                        if (screenshot.exitValue()!=0) throw new IllegalStateException("Dashboard capture failed on page "+page);
                        screenshot=null;
                    } else if (VClip.engine().windowMode()) {
                        // VulkanMod's render target screenshot can be black even when presentation succeeds.
                        long hwnd=org.lwjgl.glfw.GLFWNativeWin32.glfwGetWin32Window(mc.getWindow().handle());
                        try {
                            screenshot=new ProcessBuilder(System.getenv("VCLIP_TEST_FFMPEG"),"-nostdin","-v","error",
                                "-filter_complex","gfxcapture=hwnd="+hwnd+":capture_cursor=0:capture_border=0,hwdownload,format=bgra",
                                "-frames:v","1","-y","dashboard-vk-"+page+".png").inheritIO().start();
                            screenshotDeadline=now+10_000_000_000L;
                            return;
                        } catch(java.io.IOException e) { throw new IllegalStateException(e); }
                    } else Screenshot.grab(mc.gameDirectory,"dashboard-"+System.currentTimeMillis()+"-"+page+".png",mc.getMainRenderTarget(),1,
                            msg->System.out.println("VCLIP_UI "+msg.getString()));
                    page++;
                    if(page<7) {
                        int y=switch(page){case 1->134;case 5->532;case 6->686;default->242+54*(page-2);};
                        d.mouseClicked(new MouseButtonEvent(29*d.width/1280.,y*d.height/720.,new MouseButtonInfo(0,0)),false);
                    }else if(page==7) for(int i=0;i<10;i++)d.mouseScrolled(0,0,0,-1);
                    else if(Boolean.getBoolean("vclip.uiBench")&&page<=18) {
                        // Visit About before the editor's unsaved-project confirmation.
                        // Filter by type so earlier runs cannot push the first clip off the page.
                        switch(page) {
                            case 8 -> tap(d,29,593);
                            case 9,14 -> tap(d,29,80);
                            case 10 -> tap(d,29,404);
                            case 15 -> tap(d,29,134);
                            case 11 -> tap(d,378,381);
                            case 16 -> tap(d,186,146);
                            case 12 -> tap(d,640,311);
                            case 17 -> tap(d,640,336);
                            case 18 -> tap(d,256,146);
                            case 13 -> d.onClose();
                        }
                    } else if(page<=21&&Boolean.getBoolean("vclip.uiBench")){
                        if(page==19)tap(d,29,80);
                        int width=new int[]{1366,1920,2560}[page-19];
                        int height=new int[]{768,1080,1440}[page-19];
                        mc.options.guiScale().set(page-18);
                        org.lwjgl.glfw.GLFW.glfwSetWindowSize(mc.getWindow().handle(),width,height);
                        mc.resizeDisplay();
                    } else if(page<=25&&Boolean.getBoolean("vclip.uiBench")){
                        if(page==22){
                            mc.options.guiScale().set(1);
                            org.lwjgl.glfw.GLFW.glfwSetWindowSize(mc.getWindow().handle(),1280,720);
                            mc.resizeDisplay();
                        }else if(page==23||page==25)tap(d,913,101);
                        else tap(d,640,267);
                    } else if(page==26&&Boolean.getBoolean("vclip.uiBench")){
                        tap(d,640,267); // restore the bench layout
                        mc.options.guiScale().set(2);
                        org.lwjgl.glfw.GLFW.glfwSetWindowSize(mc.getWindow().handle(),960,600);
                        mc.resizeDisplay();
                    } else {
                        d.onClose();stage++;
                    }
                    // Give cold, external decoders time to present a frame before taking the review capture.
                    nextPage=now+switch(page){
                        case 9,12,19,20,21,26 -> 3_000_000_000L;
                        case 17 -> {
                            org.lwjgl.glfw.GLFW.glfwSetCursorPos(mc.getWindow().handle(),245,240);
                            yield 8_000_000_000L;
                        }
                        default -> 1_300_000_000L;
                    };
                }
            }
            case 7 -> {if(now>nextPage+2_000_000_000L) {stage++;mc.stop();}}
        }
    }
    private static void tap(Dashboard d,int x,int y) {
        d.mouseClicked(new MouseButtonEvent(x*d.width/1280.,y*d.height/720.,new MouseButtonInfo(0,0)),false);
    }
    private static void click(KeyMapping key) {
        KeyMapping.click(KeyBindingHelper.getBoundKeyOf(key));
    }
    public static void configure(ReplayEngine engine,boolean enabled,int fps) {
        configure(engine, enabled, fps, fps == 30 ? 30 : 5);
    }
    public static void configure(ReplayEngine engine,boolean enabled,int fps,int seconds) {
        // Keep all benchmark output inside the isolated instance, even on first migration.
        var c=new dev.vclip.config.Settings();
        c.ffmpeg=System.getenv().getOrDefault("VCLIP_TEST_FFMPEG","");
        c.recordingEnabled=enabled;
        if (Boolean.getBoolean("vclip.softwareBench")) c.encoderType="software";
        c.fps=fps;
        if (fps==120) c.resolution="480p";
        c.clipDurationSeconds=seconds;
        c.verbose=true;
        engine.apply(c);
    }
}
