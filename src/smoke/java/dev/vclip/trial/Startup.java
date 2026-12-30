package dev.vclip.trial;

import dev.vclip.VClip;
import dev.vclip.gui.Dashboard;
import dev.vclip.keybind.Keys;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.gui.screens.TitleScreen;

/** Separate Fabric mod, run only in a fresh, isolated production client. */
public final class Startup implements ClientModInitializer {
    private Dashboard dashboard;
    private int readyTicks;
    private int ticks;

    @Override
    public void onInitializeClient() {
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (++ticks > 2400) throw new IllegalStateException("Studio did not open");
            if (mc.getOverlay() != null) return;
            if (dashboard == null && mc.screen instanceof TitleScreen) {
                var keys = Keys.register();
                if (VClip.engine() == null || keys != Keys.register() || keys.save == keys.shot)
                    throw new IllegalStateException("VClip initialization failed");
                dashboard = new Dashboard(VClip.engine(), keys);
                mc.setScreen(dashboard);
            } else if (dashboard != null && mc.screen == dashboard && dashboard.ready() && ++readyTicks == 30) {
                dashboard.onClose();
                System.out.println("VCLIP_STARTUP_OK");
                mc.stop();
            }
        });
    }
}
