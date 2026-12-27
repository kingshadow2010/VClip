package dev.vclip;

import dev.vclip.capture.GlCapture;
import dev.vclip.gui.Dashboard;
import dev.vclip.keybind.Keys;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.*;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.Identifier;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.LoggerFactory;

public final class VClip implements ClientModInitializer {
    private static final AtomicBoolean initialized=new AtomicBoolean();
    private static final GlCapture capture=new GlCapture();
    private static ReplayEngine engine;
    private static boolean vulkan;
    private static boolean connected;
    private static long readbackRetry;
    public static ReplayEngine engine(){ return engine; }
    @Override public void onInitializeClient(){
        if(!initialized.compareAndSet(false,true)) return;
        var loader=FabricLoader.getInstance();
        engine=new ReplayEngine(loader.getGameDir().toAbsolutePath().normalize());
        vulkan=loader.isModLoaded("vulkanmod") || Boolean.getBoolean("vclip.windowCapture");
        // ClientLevel and the local player can both change within one play connection.
        ClientPlayConnectionEvents.JOIN.register((handler,sender,mc)->connected=true);
        ClientPlayConnectionEvents.DISCONNECT.register((handler,mc)->{
            connected=false;
            readbackRetry=0;
            if(engine!=null) engine.disconnect();
        });
        Keys keys=Keys.register();
        ClientLifecycleEvents.CLIENT_STARTED.register(mc->
            Dashboard.prime(engine,mc.getWindow().getWidth(),mc.getWindow().getHeight()));
        ClientTickEvents.END_CLIENT_TICK.register(mc->{
            if(engine.settings().desktopCapture) update(mc);
            else if(vulkan) {
                if(!System.getProperty("os.name").startsWith("Windows")) {
                    engine.block("VulkanMod capture requires Windows Graphics Capture");
                } else {
                    long hwnd=org.lwjgl.glfw.GLFWNativeWin32.glfwGetWin32Window(mc.getWindow().handle());
                    if(hwnd!=0) {
                        engine.captureWindow(hwnd);
                        update(mc);
                    } else engine.world(connected,true);
                }
            }
            keys.tick(mc,engine,()->mc.setScreen(new Dashboard(engine,keys)));
        });
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("vclip","status"),(graphics,delta)->hud(graphics));
        ClientLifecycleEvents.CLIENT_STOPPING.register(mc->{
            capture.close();
            dev.vclip.capture.StillCapture.stop();
            ReplayEngine old=engine;
            engine=null;
            old.close();
        });
    }
    public static void present(){
        if(engine==null || vulkan || engine.settings().desktopCapture) return;
        Minecraft mc=Minecraft.getInstance();
        if(mc==null) return;
        update(mc);
    }
    private static void update(Minecraft mc) {
        var window=mc.getWindow();
        boolean desktop=engine.settings().desktopCapture;
        boolean pause=mc.getOverlay()!=null || (mc.screen instanceof Dashboard screen && !screen.recordingAllowed())
                || (!desktop && (mc.isPaused() || window.isMinimized() || !mc.isWindowActive()));
        boolean inWorld=connected && mc.level!=null && mc.player!=null;
        engine.world(connected,pause || !inWorld);
        if(vulkan) return;
        var live=engine.live();
        if(desktop || live==null || live.video().cfg.desktopCapture || !inWorld) {capture.close();return;}
        if(pause || System.nanoTime()<readbackRetry) return;
        try {
            capture.present(live.video(),window.getWidth(),window.getHeight(),live.timeline().time(System.nanoTime()));
        } catch (RuntimeException | LinkageError ex) {
            LoggerFactory.getLogger("VClip").error("Capture stopped",ex);
            readbackRetry=System.nanoTime()+2_000_000_000L;
            engine.notice("Retrying OpenGL readback · "+ex.getMessage());
            capture.close();
        }
    }
    private static void hud(GuiGraphics g){
        var mc=Minecraft.getInstance();
        if(engine==null || mc.options.hideGui || mc.screen instanceof Dashboard) return;
        var cfg=engine.settings();
        var msg=engine.notice();
        boolean toast=cfg.showNotifications && msg.until()>System.nanoTime();
        boolean desktop=cfg.desktopCapture && cfg.recordingEnabled;
        if(!toast && !desktop && (!cfg.showHudIndicator || !cfg.recordingEnabled)) return;
        var live=engine.live();
        boolean ready=live!=null && live.video().ring.seconds()>0;
        String text=toast ? msg.text() : engine.saving() ? "Saving…" :
                ready ? "VClip  "+(int)live.video().ring.displaySeconds()+"s" : engine.status();
        if(desktop) text="Desktop  ·  "+text;
        text=mc.font.plainSubstrByWidth(text.replace('\n',' '),Math.min(270,g.guiWidth()-40));
        int x=g.guiWidth()-mc.font.width(text)-26;
        g.fill(x,7,g.guiWidth()-6,23,0xc4131320);
        g.fill(x+5,13,x+9,17,ready?0xff62dfbd:0xffad92fa);
        g.drawString(mc.font,text,x+14,11,0xffeeeefa,false);
    }
}
