package dev.vclip.capture;

import dev.vclip.encoder.Processes;
import dev.vclip.encoder.VideoSession;
import java.io.*;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** Windows Graphics Capture for VulkanMod. Never select a desktop or search by window title. */
public final class WindowCapture implements AutoCloseable {
    private final Process child;
    private final long hwnd;
    private final Thread reader, errors;
    private final Processes.Tail tail=new Processes.Tail();
    private final Timeline clock;
    private volatile boolean closed, receivedFrame;
    private volatile String problem;
    private volatile long last;

    public WindowCapture(long hwnd, VideoSession video, Timeline clock) throws IOException {
        if (hwnd==0) throw new IOException("Minecraft window unavailable");
        this.hwnd=hwnd;
        this.clock=clock;
        var cfg=video.cfg;
        String filter="gfxcapture=hwnd="+Long.toUnsignedString(hwnd)+":capture_cursor=0:capture_border=0"
                +":resize_mode=scale_aspect:width="+cfg.width()+":height="+cfg.height()
                +":max_framerate="+cfg.fps+",hwdownload,format=bgra,format="+video.inputFormat;
        child=new ProcessBuilder(List.of(video.tools.ffmpeg(),"-nostdin","-loglevel","error",
                "-filter_complex_threads","1","-filter_complex",filter,"-fps_mode","passthrough","-threads","1",
                "-c:v","rawvideo","-f","rawvideo","pipe:1")).start();
        last=clock.time(System.nanoTime());
        errors=Processes.drain(child.getErrorStream(),tail);
        reader=Thread.ofPlatform().daemon().name("VClip window").start(()->read(video.frames));
    }

    private void read(FrameQueue queue) {
        try (InputStream in=child.getInputStream()) {
            while(!closed) {
                FrameQueue.Frame frame=queue.awaitFree();
                try {
                    for(int off=0;off<frame.pixels.length;off+=65536) {
                        int length=Math.min(65536,frame.pixels.length-off);
                        if(in.readNBytes(frame.pixels,off,length)!=length)
                            throw new EOFException("Window capture ended");
                    }
                    last=clock.time(System.nanoTime());
                    receivedFrame=true;
                    if (!closed && !clock.paused()) {
                        queue.submit(frame,last);
                        frame=null;
                    }
                } finally { if(frame!=null) queue.release(frame); }
            }
        } catch (InterruptedException ex) { Thread.currentThread().interrupt(); }
        catch (IOException | RuntimeException | OutOfMemoryError ex) { if(!closed) problem=ex.toString(); }
    }

    public boolean targets(long handle) { return hwnd==handle; }

    public String error() {
        if(problem!=null) return "VulkanMod capture: "+problem+" "+tail;
        // Creating the D3D device and starting FFmpeg can take longer than a live frame gap.
        long timeout=TimeUnit.SECONDS.toNanos(receivedFrame ? 5 : 12);
        return clock.time(System.nanoTime())-last>timeout ?
            "No frames from Windows Graphics Capture. Try windowed mode." : null;
    }

    @Override public void close() {
        closed=true;
        child.toHandle().destroyForcibly();
        reader.interrupt();
        try {
            child.waitFor(1,TimeUnit.SECONDS);
            reader.join(1000);
            errors.join(500);
        } catch(InterruptedException ex){Thread.currentThread().interrupt();}
    }
}
