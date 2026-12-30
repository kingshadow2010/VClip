package dev.vclip.capture;

import dev.vclip.encoder.Processes;
import dev.vclip.encoder.VideoSession;
import java.io.*;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** Windows Graphics Capture. A missing window must never fall back to monitor capture. */
public final class WindowCapture implements AutoCloseable {
    private final boolean desktop;
    private final Process child;
    private final long hwnd;
    private final Thread reader, errors;
    private final Processes.Tail tail=new Processes.Tail();
    private final Timeline clock;
    private volatile boolean closed, receivedFrame;
    private volatile String problem;
    private volatile long last;

    public WindowCapture(long hwnd, VideoSession video, Timeline clock) throws IOException {
        desktop=video.cfg.desktopCapture;
        if (!desktop && hwnd==0) throw new IOException("Minecraft window unavailable");
        this.hwnd=hwnd;
        this.clock=clock;
        var cfg=video.cfg;
        String target=desktop ? primaryDisplay() : "hwnd="+Long.toUnsignedString(hwnd)+":capture_cursor=0:capture_border=0";
        String filter="gfxcapture="+target
                +":resize_mode=scale_aspect:width="+cfg.width()+":height="+cfg.height()
                +":max_framerate="+cfg.fps+",hwdownload,format=bgra,format="+video.inputFormat;
        child=new ProcessBuilder(List.of(video.tools.ffmpeg(),"-nostdin","-loglevel","error",
                "-filter_complex_threads","1","-filter_complex",filter,"-fps_mode","passthrough","-threads","1",
                "-c:v","rawvideo","-f","rawvideo","pipe:1")).start();
        last=clock.time(System.nanoTime());
        errors=Processes.drain(child.getErrorStream(),tail);
        reader=Thread.ofPlatform().daemon().name(desktop?"VClip desktop":"VClip window").start(()->read(video.frames));
    }

    private static String primaryDisplay() throws IOException {
        if (!System.getProperty("os.name").startsWith("Windows")) throw new IOException("Desktop capture requires Windows");
        try {
            // MONITOR_DEFAULTTOPRIMARY resolves a null HWND to the primary display.
            var monitor=com.sun.jna.platform.win32.User32.INSTANCE.MonitorFromWindow(null,1);
            if (monitor==null) throw new IOException("Primary monitor unavailable");
            long handle=com.sun.jna.Pointer.nativeValue(monitor.getPointer());
            if (handle==0) throw new IOException("Primary monitor unavailable");
            return "hmonitor="+Long.toUnsignedString(handle)+":capture_cursor=1:display_border=1";
        } catch (LinkageError | RuntimeException ex) {
            throw new IOException("Cannot identify primary display",ex);
        }
    }

    private void read(FrameQueue queue) {
        try (InputStream in=child.getInputStream()) {
            while(!closed) {
                FrameQueue.Frame frame=queue.awaitFree();
                try {
                    for(int off=0;off<frame.pixels.length;off+=65536) {
                        int length=Math.min(65536,frame.pixels.length-off);
                        if(in.readNBytes(frame.pixels,off,length)!=length)
                            throw new EOFException(desktop?"Desktop capture ended":"Window capture ended");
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
        catch (IOException | RuntimeException | OutOfMemoryError ex) {
            if (closed) return;
            // stdout can close before the stderr reader has drained FFmpeg's device error.
            if (ex instanceof EOFException) {
                try { errors.join(250); }
                catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); }
            }
            if (!closed) problem=diagnostic(desktop, ex.toString(), tail.toString());
        }
    }

    static String diagnostic(boolean desktop, String cause, String detail) {
        String source = desktop ? "Desktop capture" : "Window capture";
        String reason = deviceUnavailable(detail) ? "D3D11 device unavailable. Check your graphics driver and Windows session. "
                : detail.contains("No such filter: 'gfxcapture'") ? "Install FFmpeg with gfxcapture support. " : "";
        return (source + ": " + reason + cause + " " + detail).stripTrailing();
    }

    public static boolean deviceUnavailable(String detail) {
        return detail != null && detail.contains("Failed to create D3D11VA device");
    }

    public boolean hasFrame() { return receivedFrame; }
    public boolean targets(long handle) { return desktop || hwnd==handle; }

    // A stationary monitor may stop delivering updates while the WGC process remains healthy.
    public boolean idleDesktop() {
        return desktop && receivedFrame && problem==null && child.isAlive() && clock.time(System.nanoTime())-last>TimeUnit.SECONDS.toNanos(5);
    }

    public String error() {
        if (problem!=null) return problem;
        // Creating the D3D device and starting FFmpeg can take longer than a live frame gap.
        long timeout=TimeUnit.SECONDS.toNanos(!receivedFrame ? 12 : desktop ? 60 : 5);
        return clock.time(System.nanoTime())-last>timeout ?
            (desktop ? "No updates from the primary display" :
             "No frames from Windows Graphics Capture. Try windowed mode.") : null;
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
