package dev.vclip.gui;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;

/** One opaque line of Studio text at the same pixel density as the editor. */
final class StatusStrip extends Canvas {
    static final int HEIGHT = 24;
    private final BufferedImage raster;
    private final int width;
    private String previous;

    StatusStrip(int width, int pixelsWide, int pixelsHigh) {
        this.width = width;
        raster = new BufferedImage(pixelsWide, pixelsHigh, BufferedImage.TYPE_INT_ARGB);
    }

    int[] update(String label, boolean emphasis) {
        if (label.equals(previous) && emphasized == emphasis) return null;
        var draw = raster.createGraphics();
        try {
            draw.scale(raster.getWidth() / (double) width, raster.getHeight() / (double) HEIGHT);
            begin(draw, -1, -1);
            round(0, 0, width, HEIGHT, 0, BG);
            text(label, 0, HEIGHT / 2, 13, emphasis ? INK : SUB, emphasis, width);
        } finally {
            g = null;
            draw.dispose();
        }
        previous = label;
        emphasized = emphasis;
        return abgr(raster);
    }

    private boolean emphasized;

    static int[] abgr(BufferedImage image) {
        int[] data = ((DataBufferInt) image.getRaster().getDataBuffer()).getData();
        for (int i = 0; i < data.length; i++) {
            int c = data[i];
            data[i] = (c & 0xff00ff00) | ((c & 255) << 16) | ((c >> 16) & 255);
        }
        return data;
    }
}
