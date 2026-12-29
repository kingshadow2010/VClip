package dev.vclip.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

/** Render-thread owner of one fixed-size Studio surface. Pixels are packed ABGR. */
final class StudioTexture implements AutoCloseable {
    final int width, height;
    private final ResourceLocation id;
    private final DynamicTexture texture;

    StudioTexture(ResourceLocation id, String name, int width, int height) {
        this.id = id;
        this.width = width;
        this.height = height;
        texture = new DynamicTexture( width, height, false);
        Minecraft.getInstance().getTextureManager().register(id, texture);
    }

    void put(int[] data) {
        if (data.length != width * height) throw new IllegalArgumentException("Wrong surface size");
        var image = texture.getPixels();
        for (int y = 0, i = 0; y < height; y++) {
            for (int x = 0; x < width; x++) image.setPixelRGBA(x, y, data[i++]);
        }
    }

    void upload() {
        texture.upload();
    }

    void draw(GuiGraphics graphics, int x, int y, int w, int h) {
        graphics.blit(id, x, y, w, h, 0f, 0f, width, height, width, height);
    }

    @Override public void close() {
        Minecraft.getInstance().getTextureManager().release(id);
    }
}
