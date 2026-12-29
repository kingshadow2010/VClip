package dev.vclip.gui;

import java.nio.IntBuffer;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.resources.Identifier;
import org.lwjgl.system.MemoryUtil;

/** Render-thread owner of one fixed-size Studio surface. Pixels are packed ABGR. */
final class StudioTexture implements AutoCloseable {
    final int width, height;
    private final String name;
    private final NativeImage image;
    private TextureResources gpu;
    private final IntBuffer pixels;

    StudioTexture(Identifier id, String name, int width, int height) {
        this.name = name;
        this.width = width;
        this.height = height;
        image = new NativeImage( width, height, false);
        pixels = MemoryUtil.memIntBuffer(image.getPointer(), width * height);
    }

    void put(int[] data) {
        if (data.length != width * height) throw new IllegalArgumentException("Wrong surface size");
        pixels.clear().put(data);
    }

    void upload() {
        if (gpu == null) gpu = TextureResources.from2dImage(() -> name, image);
        else image.writeToGpuTexture(RenderSystem.getDevice().createCommandEncoder(), gpu.texture());
    }

    void draw(GuiGraphicsExtractor graphics, int x, int y, int w, int h) {
        graphics.blit(gpu.textureView(), gpu.sampler(), x, y, w, h, 0f, 1f, 0f, 1f);
    }

    @Override public void close() {
        try { if (gpu != null) gpu.close(); }
        finally { image.close(); }
    }
}
