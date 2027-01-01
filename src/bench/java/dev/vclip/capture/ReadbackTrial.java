package dev.vclip.capture;

import dev.vclip.config.Settings;
import static org.lwjgl.opengl.GL32C.*;

/** Runs once, before the benchmark clock, against a disposable source framebuffer. */
public final class ReadbackTrial {
    private static final int W = 160, H = 90;

    private static void require(boolean ok, String reason) {
        if (!ok) throw new IllegalStateException("Capture regression: " + reason);
    }

    private static void paint(boolean blue) {
        glDisable(GL_SCISSOR_TEST);
        glDisable(GL_FRAMEBUFFER_SRGB);
        glClearBufferfv(GL_COLOR, 0, new float[]{0, 1, 0, 1});
        glEnable(GL_SCISSOR_TEST);
        glScissor(0, H / 2, W, H / 2);
        glClearBufferfv(GL_COLOR, 0, blue ? new float[]{0, 0, 1, 1} : new float[]{1, 0, 0, 1});
    }

    public static void verify(int fps) {
        var cfg = new Settings();
        cfg.resolution = "custom";
        cfg.customWidth = W;
        cfg.customHeight = H;
        cfg.fps = fps;
        var frames = new FrameQueue(cfg.frameBytes());
        int read = glGetInteger(GL_READ_FRAMEBUFFER_BINDING), draw = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
        int render = glGetInteger(GL_RENDERBUFFER_BINDING), pack = glGetInteger(GL_PIXEL_PACK_BUFFER_BINDING);
        int row = glGetInteger(GL_PACK_ROW_LENGTH);
        int rows = glGetInteger(GL_PACK_SKIP_ROWS), skip = glGetInteger(GL_PACK_SKIP_PIXELS);
        int align = glGetInteger(GL_PACK_ALIGNMENT);
        boolean scissor = glIsEnabled(GL_SCISSOR_TEST), srgb = glIsEnabled(GL_FRAMEBUFFER_SRGB);
        int[] box = new int[4];
        glGetIntegerv(GL_SCISSOR_BOX, box);
        int source = glGenFramebuffers(), color = glGenRenderbuffers(), sentinel = glGenBuffers();
        try (var capture = new GlCapture()) {
            glBindFramebuffer(GL_FRAMEBUFFER, source);
            glBindRenderbuffer(GL_RENDERBUFFER, color);
            glRenderbufferStorage(GL_RENDERBUFFER, GL_RGBA8, W, H);
            glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_RENDERBUFFER, color);
            require(glCheckFramebufferStatus(GL_FRAMEBUFFER) == GL_FRAMEBUFFER_COMPLETE, "test framebuffer");
            glBindBuffer(GL_PIXEL_PACK_BUFFER, sentinel);
            for (int i = 0; i < 8; i++) {
                boolean blue = i % 2 == 0;
                paint(blue);
                if (blue) glEnable(GL_FRAMEBUFFER_SRGB);
                else glDisable(GL_SCISSOR_TEST);
                glPixelStorei(GL_PACK_ROW_LENGTH, blue ? W + 2 : 0);
                glPixelStorei(GL_PACK_SKIP_ROWS, blue ? 1 : 0);
                glPixelStorei(GL_PACK_SKIP_PIXELS, blue ? 2 : 0);
                glPixelStorei(GL_PACK_ALIGNMENT, blue ? 8 : 4);
                long stamp = 1_000_000_000L + i * 1_000_000_000L / fps;
                capture.present(frames, cfg, source, W, H, stamp);
                glFinish(); // Only the isolated test waits. Drain before the next slot.
                capture.present(frames, cfg, source, W, H, stamp + 1);
                capture.present(frames, cfg, source, W, H, stamp + 2);
                require(glGetInteger(GL_PIXEL_PACK_BUFFER_BINDING) == sentinel &&
                        glGetInteger(GL_PACK_ROW_LENGTH) == (blue ? W + 2 : 0) &&
                        glGetInteger(GL_PACK_SKIP_ROWS) == (blue ? 1 : 0) &&
                        glGetInteger(GL_PACK_SKIP_PIXELS) == (blue ? 2 : 0) &&
                        glGetInteger(GL_PACK_ALIGNMENT) == (blue ? 8 : 4) &&
                        glIsEnabled(GL_FRAMEBUFFER_SRGB) == blue &&
                        glGetInteger(GL_READ_FRAMEBUFFER_BINDING) == source &&
                        glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING) == source &&
                        glGetInteger(GL_RENDERBUFFER_BINDING) == color && glIsEnabled(GL_SCISSOR_TEST) == blue,
                        "GL state restoration");
                require(frames.depth() == 1 && frames.dropped.sum() == 0, "frame pacing");
                var frame = frames.poll();
                require(frame != null && frame.nanos == stamp && frame.slot() == i, "readback timestamp and slot");
                try {
                    byte[] pixels = frame.pixels;
                    int bottom = (H - 1) * W * 4;
                    require((pixels[0] & 255) == (blue ? 255 : 0) && (pixels[2] & 255) == (blue ? 0 : 255)
                            && pixels[1] == 0 && (pixels[bottom + 1] & 255) == 255, "BGRA or orientation");
                } finally {
                    frames.release(frame);
                }
            }
            System.out.println("VCLIP_READBACK_OK " + fps + " 8");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Readback trial interrupted", e);
        } finally {
            glBindFramebuffer(GL_READ_FRAMEBUFFER, read);
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, draw);
            glBindRenderbuffer(GL_RENDERBUFFER, render);
            glBindBuffer(GL_PIXEL_PACK_BUFFER, pack);
            glPixelStorei(GL_PACK_ROW_LENGTH, row);
            glPixelStorei(GL_PACK_SKIP_ROWS, rows);
            glPixelStorei(GL_PACK_SKIP_PIXELS, skip);
            glPixelStorei(GL_PACK_ALIGNMENT, align);
            glScissor(box[0], box[1], box[2], box[3]);
            if (scissor) glEnable(GL_SCISSOR_TEST); else glDisable(GL_SCISSOR_TEST);
            if (srgb) glEnable(GL_FRAMEBUFFER_SRGB); else glDisable(GL_FRAMEBUFFER_SRGB);
            glDeleteBuffers(sentinel);
            glDeleteRenderbuffers(color);
            glDeleteFramebuffers(source);
        }
    }
}
