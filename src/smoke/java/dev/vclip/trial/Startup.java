package dev.vclip.trial;

import dev.vclip.VClip;
import dev.vclip.capture.SmokeShot;
import dev.vclip.gui.Dashboard;
import java.util.concurrent.CompletableFuture;
import dev.vclip.keybind.Keys;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.gui.screens.TitleScreen;

/** Separate Fabric mod, run only in a fresh, isolated production client. */
public final class Startup implements ClientModInitializer {
    private Dashboard dashboard;
    private CompletableFuture<String> screenshot;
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
                for (var key : java.util.List.of(keys.open, keys.save, keys.shot)) {
                    int registrations = 0;
                    for (var mapping : mc.options.keyMappings) if (mapping == key) registrations++;
                    if (registrations != 1 || key.isUnbound())
                        throw new IllegalStateException("Missing, duplicate or unbound VClip control");
                }
                if (keys.open.same(keys.save) || keys.open.same(keys.shot) || keys.save.same(keys.shot))
                    throw new IllegalStateException("Studio, replay and screenshot keys must be distinct");
                dashboard = new Dashboard(VClip.engine(), keys);
                mc.setScreen(dashboard);
            } else if (dashboard != null && mc.screen == dashboard && dashboard.ready() && ++readyTicks == 30) {
                screenshot = SmokeShot.verify(mc, VClip.engine());
            } else if (screenshot != null && screenshot.isDone()) {
                System.out.println("VCLIP_PNG_OK " + screenshot.join());
                dashboard.onClose();
                System.out.println("VCLIP_STARTUP_OK");
                mc.stop();
            }
        });
    }
}
