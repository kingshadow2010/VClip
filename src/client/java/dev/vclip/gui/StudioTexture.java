package dev.vclip.gui;

import java.nio.IntBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import org.lwjgl.system.MemoryUtil;

/** Render-thread owner of one fixed-size Studio surface. Pixels are packed ABGR. */
final class StudioTexture implements AutoCloseable {
    final int width, height;
    private final Identifier id;
    private final DynamicTexture texture;
    private final IntBuffer pixels;

    StudioTexture(Identifier id, String name, int width, int height) {
        this.id = id;
        this.width = width;
        this.height = height;
        texture = new DynamicTexture(name, width, height, false);
        pixels = MemoryUtil.memIntBuffer(texture.getPixels().getPointer(), width * height);
        Minecraft.getInstance().getTextureManager().register(id, texture);
    }

    void put(int[] data) {
        if (data.length != width * height) throw new IllegalArgumentException("Wrong surface size");
        pixels.clear().put(data);
    }

    void upload() {
        texture.upload();
    }

    void draw(GuiGraphics graphics, int x, int y, int w, int h) {
        graphics.blit(RenderPipelines.GUI_TEXTURED, id, x, y, 0f, 0f, w, h, width, height, width, height);
    }

    @Override public void close() {
        Minecraft.getInstance().getTextureManager().release(id);
    }
}
