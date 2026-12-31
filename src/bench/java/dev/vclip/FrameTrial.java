package dev.vclip;

import java.lang.management.ManagementFactory;
import java.nio.file.*;
import java.util.*;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.resources.Identifier;

/** Compiled alone in -Pbare, with no VClip entrypoint, code or mixin. */
public final class FrameTrial implements ClientModInitializer {
    public interface Scenario {
        String step(Minecraft mc,double seconds);
    }
    private final Scenario scenario;
    private final com.sun.management.OperatingSystemMXBean os=(com.sun.management.OperatingSystemMXBean)
        ManagementFactory.getOperatingSystemMXBean();
    private boolean launched;
    private long start,last,sample;
    private String mode="";
    private int count;
    private final long[] deltas=new long[32768];
    public FrameTrial(){this(null);}
    public FrameTrial(Scenario scenario){this.scenario=scenario;}
    public void onInitializeClient(){
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("trial","frames"),(g,d)->{
            long now=System.nanoTime();
            if(last!=0&&count<deltas.length)deltas[count++]=now-last;
            last=now;
        });
    }
    private void tick(Minecraft mc){
        if(!launched&&mc.screen instanceof TitleScreen&&mc.getOverlay()==null){
            if(!Path.of("").toAbsolutePath().endsWith(Path.of("run","bench"))||
                    !Files.exists(Path.of("saves/VClip-benchmark/level.dat")))throw new IllegalStateException("Missing test world");
            launched=true;
            mc.options.pauseOnLostFocus=false;
            mc.options.enableVsync().set(false);
            mc.options.framerateLimit().set(120);
            mc.options.renderDistance().set(4);
            mc.options.simulationDistance().set(5);
            // Keep the benchmark off the desktop without iconifying it. A
            // minimized client throttles to 10 FPS and suspends game capture.
            if(Boolean.getBoolean("vclip.hiddenTrial")){
                org.lwjgl.glfw.GLFW.glfwHideWindow(mc.getWindow().handle());
                System.out.println("TRIAL_WINDOW hidden");
            }
            mc.createWorldOpenFlows().openWorld("VClip-benchmark",mc::stop);
        }
        if(mc.player==null||mc.level==null||mc.getOverlay()!=null)return;
        if(mc.getWindow().isMinimized())
            throw new IllegalStateException("Invalid benchmark: minimized window suspends game capture");
        mc.setWindowActive(true);
        mc.getFramerateLimitTracker().onInputReceived();
        if(mc.screen instanceof net.minecraft.client.gui.screens.PauseScreen)mc.setScreen(null);
        long now=System.nanoTime();
        if(start==0)start=now+20_000_000_000L;
        double t=(now-start)/1e9;
        mc.player.setYRot(45);mc.player.setXRot(10);
        String next=scenario==null?(t<0?"warm":t<14?"bare":"end"):scenario.step(mc,t);
        if(!mode.equals(next)){
            if(count>0){
                Arrays.sort(deltas,0,count);
                System.out.printf(Locale.ROOT,"TIMES %s %.2f %.2f %.2f %.2f%n",mode,
                    deltas[count/2]/1e6,deltas[(count-1)*95/100]/1e6,deltas[(count-1)*99/100]/1e6,deltas[count-1]/1e6);
                int n=(count+99)/100;
                double tail=0;
                for(int i=count-n;i<count;i++)tail+=deltas[i];
                System.out.printf(Locale.ROOT,"TRIAL %s %d %.2f %.2f%n",mode,count,1e9/deltas[count/2],n*1e9/tail);
            }
            count=0;last=0;mode=next;
            if(mode.equals("end")){mc.stop();return;}
        }
        if(now-sample>900_000_000L){
            sample=now;
            var rt=Runtime.getRuntime();
            System.out.printf(Locale.ROOT,"LOAD %s %d %d %.2f %.2f %d%n",mode,System.currentTimeMillis(),ProcessHandle.current().pid(),
                os.getProcessCpuLoad()*100,os.getCpuLoad()*100,(rt.totalMemory()-rt.freeMemory())>>20);
        }
    }
}
