package dev.vclip.capture;

import dev.vclip.encoder.VideoSession;
import java.nio.ByteBuffer;
import static org.lwjgl.opengl.GL32C.*;

/** Render-thread only. Blit the presented back buffer, then poll older DMA fences without waiting. */
public final class GlCapture implements AutoCloseable {
    private final int[] buffers = new int[3];
    private final long[] fence = new long[3], times = new long[3];
    private int fbo, color, head, size, w, h;
    private long due,origin;
    private VideoSession active;

    public void present(VideoSession session, int width, int height, long now) {
        if (active != session) close();
        if (session == null || width < 1 || height < 1) return;
        if (size==0 && now < due) return;
        int pack = glGetInteger(GL_PIXEL_PACK_BUFFER_BINDING);
        try {
            // Drain signalled fences after a slow frame. Never wait on the GPU.
            while (size>0 && poll(session.frames)) { }
            if (now < due) return;
            if(active==null)origin=now;
            // Select at most one capture per presentation slot. Match the encoder's rounding
            // even at non-integer ratios such as 117 game frames to 60 video frames.
            int fps=session.cfg.fps;
            long slot=VideoSession.slot(now,origin,fps);
            due=origin+((2*slot+1)*500_000_000L+fps-1)/fps;
            if (size==buffers.length) {
                session.frames.dropped.increment();
                return;
            }
            int read = glGetInteger(GL_READ_FRAMEBUFFER_BINDING);
            int draw = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
            int render = glGetInteger(GL_RENDERBUFFER_BINDING);
            boolean scissor = glIsEnabled(GL_SCISSOR_TEST), srgb = glIsEnabled(GL_FRAMEBUFFER_SRGB);
            int row = glGetInteger(GL_PACK_ROW_LENGTH), rows = glGetInteger(GL_PACK_SKIP_ROWS);
            int skip = glGetInteger(GL_PACK_SKIP_PIXELS), align = glGetInteger(GL_PACK_ALIGNMENT);
            try {
                if (active==null) init(session);
                glDisable(GL_SCISSOR_TEST);
                glDisable(GL_FRAMEBUFFER_SRGB);
                glPixelStorei(GL_PACK_ROW_LENGTH,0);
                glPixelStorei(GL_PACK_SKIP_ROWS,0);
                glPixelStorei(GL_PACK_SKIP_PIXELS,0);
                glPixelStorei(GL_PACK_ALIGNMENT,4);
                glBindFramebuffer(GL_READ_FRAMEBUFFER,0);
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

    private void init(VideoSession session) {
        active=session;
        w=session.cfg.width();
        h=session.cfg.height();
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
            glBufferData(GL_PIXEL_PACK_BUFFER,session.cfg.frameBytes(),GL_STREAM_READ);
            if (glGetBufferParameteri(GL_PIXEL_PACK_BUFFER,GL_BUFFER_SIZE)!=session.cfg.frameBytes())
                throw new IllegalStateException("Could not reserve frame buffer");
        }
    }

    private boolean poll(FrameQueue queue) {
        int state=glClientWaitSync(fence[head],0,0);
        if (state==GL_TIMEOUT_EXPIRED) return false;
        if (state==GL_WAIT_FAILED) throw new IllegalStateException("GPU readback failed");
        glDeleteSync(fence[head]);
        fence[head]=0;
        glBindBuffer(GL_PIXEL_PACK_BUFFER,buffers[head]);
        var frame=queue.acquire();
        if (frame!=null) {
            try {
                ByteBuffer map=glMapBufferRange(GL_PIXEL_PACK_BUFFER,0,frame.pixels.length,GL_MAP_READ_BIT);
                if (map==null) throw new IllegalStateException("Unable to map readback buffer");
                try { map.get(frame.pixels); }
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
        return true;
    }

    @Override public void close() {
        for (int i=0;i<buffers.length;i++) {
            if (fence[i]!=0) glDeleteSync(fence[i]);
            if (buffers[i]!=0) glDeleteBuffers(buffers[i]);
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
