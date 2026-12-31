package dev.vclip.capture;

import dev.vclip.config.Settings;
import dev.vclip.encoder.VideoSession;
import java.nio.ByteBuffer;
import static org.lwjgl.opengl.GL32C.*;

/** Render-thread only. Blit the presented back buffer, then poll older DMA fences without waiting. */
public final class GlCapture implements AutoCloseable {
    private final int[] buffers = new int[3];
    private final long[] fence = new long[3], times = new long[3];
    private final ByteBuffer[] views = new ByteBuffer[buffers.length];
    private int fbo, color, head, size, w, h;
    private long due,origin;
    private FrameQueue active;

    public void present(VideoSession session, int width, int height, long now) {
        if (session == null) {
            if (active != null) close();
            return;
        }
        present(session.frames, session.cfg, 0, width, height, now);
    }
    void present(FrameQueue frames, Settings cfg, int source, int width, int height, long now) {
        if (active != frames) close();
        if (width < 1 || height < 1) return;
        boolean readable = size > 0 && signalled();
        boolean submit = now >= due;
        // Polling an unfinished fence alone does not change pixel pack state.
        if (!readable && !submit) return;
        if (submit) {
            if(active==null)origin=now;
            // Select at most one capture per presentation slot. Match the encoder's rounding
            // even at non-integer ratios such as 117 game frames to 60 video frames.
            int fps=cfg.fps;
            long slot=VideoSession.slot(now,origin,fps);
            due=origin+((2*slot+1)*500_000_000L+fps-1)/fps;
            if (!readable && size == buffers.length) {
                frames.dropped.increment();
                return;
            }
        }
        int pack = glGetInteger(GL_PIXEL_PACK_BUFFER_BINDING);
        try {
            if (readable) {
                do {
                    drain(frames);
                } while (size > 0 && signalled());
            }
            if (!submit) return;
            int read = glGetInteger(GL_READ_FRAMEBUFFER_BINDING);
            int draw = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
            int render = glGetInteger(GL_RENDERBUFFER_BINDING);
            boolean scissor = glIsEnabled(GL_SCISSOR_TEST), srgb = glIsEnabled(GL_FRAMEBUFFER_SRGB);
            int row = glGetInteger(GL_PACK_ROW_LENGTH), rows = glGetInteger(GL_PACK_SKIP_ROWS);
            int skip = glGetInteger(GL_PACK_SKIP_PIXELS), align = glGetInteger(GL_PACK_ALIGNMENT);
            try {
                if (active==null) init(frames, cfg);
                glDisable(GL_SCISSOR_TEST);
                glDisable(GL_FRAMEBUFFER_SRGB);
                glPixelStorei(GL_PACK_ROW_LENGTH,0);
                glPixelStorei(GL_PACK_SKIP_ROWS,0);
                glPixelStorei(GL_PACK_SKIP_PIXELS,0);
                glPixelStorei(GL_PACK_ALIGNMENT,4);
                glBindFramebuffer(GL_READ_FRAMEBUFFER,source);
                glBindFramebuffer(GL_DRAW_FRAMEBUFFER,fbo);
                double scale = Math.min(w/(double)width,h/(double)height);
                int dx = (w-(int)Math.round(width*scale))/2;
                int dy = (h-(int)Math.round(height*scale))/2;
                if (dx!=0 || dy!=0) glClearBufferfv(GL_COLOR,0,BLACK);
                glBlitFramebuffer(0,height,width,0,dx,dy,w-dx,h-dy,GL_COLOR_BUFFER_BIT,GL_LINEAR);
                int index = (head+size)%buffers.length;
                glBindFramebuffer(GL_READ_FRAMEBUFFER,fbo);
                glBindBuffer(GL_PIXEL_PACK_BUFFER,buffers[index]);
                glReadPixels(0,0,w,h,GL_BGRA,GL_UNSIGNED_BYTE,0L);
                times[index]=now;
                fence[index]=glFenceSync(GL_SYNC_GPU_COMMANDS_COMPLETE,0);
                if (fence[index]==0) throw new IllegalStateException("GPU fence creation failed");
                size++;
            } finally {
                glBindFramebuffer(GL_READ_FRAMEBUFFER,read);
                glBindFramebuffer(GL_DRAW_FRAMEBUFFER,draw);
                glBindRenderbuffer(GL_RENDERBUFFER,render);
                if (scissor) glEnable(GL_SCISSOR_TEST);
                if (srgb) glEnable(GL_FRAMEBUFFER_SRGB);
                glPixelStorei(GL_PACK_ROW_LENGTH,row);
                glPixelStorei(GL_PACK_SKIP_ROWS,rows);
                glPixelStorei(GL_PACK_SKIP_PIXELS,skip);
                glPixelStorei(GL_PACK_ALIGNMENT,align);
            }
        } finally { glBindBuffer(GL_PIXEL_PACK_BUFFER,pack); }
    }

    private static final float[] BLACK = {0,0,0,1};

    private void init(FrameQueue frames, Settings cfg) {
        active=frames;
        w=cfg.width();
        h=cfg.height();
        fbo=glGenFramebuffers();
        glBindFramebuffer(GL_FRAMEBUFFER,fbo);
        color=glGenRenderbuffers();
        glBindRenderbuffer(GL_RENDERBUFFER,color);
        glRenderbufferStorage(GL_RENDERBUFFER,GL_RGBA8,w,h);
        glFramebufferRenderbuffer(GL_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_RENDERBUFFER,color);
        if (glCheckFramebufferStatus(GL_FRAMEBUFFER)!=GL_FRAMEBUFFER_COMPLETE)
            throw new IllegalStateException("Capture framebuffer incomplete");
        for (int i=0;i<buffers.length;i++) {
            buffers[i]=glGenBuffers();
            glBindBuffer(GL_PIXEL_PACK_BUFFER,buffers[i]);
            glBufferData(GL_PIXEL_PACK_BUFFER,cfg.frameBytes(),GL_STREAM_READ);
            if (glGetBufferParameteri(GL_PIXEL_PACK_BUFFER,GL_BUFFER_SIZE)!=cfg.frameBytes())
                throw new IllegalStateException("Could not reserve frame buffer");
        }
    }

    private boolean signalled() {
        int state=glClientWaitSync(fence[head],0,0);
        if (state==GL_TIMEOUT_EXPIRED) return false;
        if (state==GL_WAIT_FAILED) throw new IllegalStateException("GPU readback failed");
        return true;
    }
    private void drain(FrameQueue queue) {
        glDeleteSync(fence[head]);
        fence[head]=0;
        glBindBuffer(GL_PIXEL_PACK_BUFFER,buffers[head]);
        var frame=queue.acquire();
        if (frame!=null) {
            try {
                ByteBuffer map=glMapBufferRange(GL_PIXEL_PACK_BUFFER,0,frame.pixels.length,GL_MAP_READ_BIT,views[head]);
                if (map==null) throw new IllegalStateException("Unable to map readback buffer");
                // Reuse only the Java view. The native mapping ends in the finally block.
                views[head] = map;
                try { map.clear().get(frame.pixels); }
                finally {
                    if (!glUnmapBuffer(GL_PIXEL_PACK_BUFFER)) throw new IllegalStateException("Corrupt GPU readback");
                }
            } catch(RuntimeException | LinkageError e) {
                queue.release(frame);
                throw e;
            }
            queue.submit(frame,times[head]);
        }
        size--;
        head=(head+1)%buffers.length;
    }

    @Override public void close() {
        for (int i=0;i<buffers.length;i++) {
            if (fence[i]!=0) glDeleteSync(fence[i]);
            if (buffers[i]!=0) glDeleteBuffers(buffers[i]);
            views[i]=null;
            buffers[i]=0;
            fence[i]=0;
        }
        if (color!=0) glDeleteRenderbuffers(color);
        if (fbo!=0) glDeleteFramebuffers(fbo);
        color=fbo=head=size=0;
        due=0;
        active=null;
    }
}
