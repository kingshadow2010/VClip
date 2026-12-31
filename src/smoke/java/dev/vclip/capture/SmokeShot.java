package dev.vclip.capture;

import dev.vclip.ReplayEngine;
import dev.vclip.media.Pictures;
import net.minecraft.client.Minecraft;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/** Trial driver only. Capture the rendered dashboard without entering a world. */
public final class SmokeShot {
    private SmokeShot() {}

    public static CompletableFuture<String> verify(Minecraft mc, ReplayEngine engine) {
        int width = mc.getWindow().getWidth();
        int height = mc.getWindow().getHeight();
        return StillCapture.capture(mc, engine)
                .thenApplyAsync(file -> inspect(file, width, height))
                .orTimeout(30, TimeUnit.SECONDS);
    }

    private static String inspect(Path file, int width, int height) {
        try {
            if (!file.getFileName().toString().endsWith(".png"))
                throw new IOException("Default screenshot is not a PNG");
            var shot = Pictures.read(file, 320);
            if (shot.width() != width || shot.height() != height)
                throw new IOException("Framebuffer " + width + "x" + height + ", screenshot "
                        + shot.width() + "x" + shot.height());
            var image = shot.pixels();
            int first = image.getRGB(0, 0) & 0xffffff;
            for (int y = 0; y < image.getHeight(); y++)
                for (int x = 0; x < image.getWidth(); x++)
                    if ((image.getRGB(x, y) & 0xffffff) != first) return width + "x" + height;
            throw new IOException("Blank dashboard screenshot");
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }
}
