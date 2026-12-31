package dev.vclip.capture;

import dev.vclip.ReplayEngine;
import dev.vclip.media.Pictures;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Own at most one native screenshot across the asynchronous readback and file write. */
public final class StillCapture {
    private static final AtomicBoolean busy=new AtomicBoolean();
    private static final ExecutorService writer=Executors.newSingleThreadExecutor(
            Thread.ofPlatform().daemon().name("VClip still writer").factory());
    private StillCapture(){}
    public static void take(Minecraft client,ReplayEngine engine) {
        if(client.level==null || client.getOverlay()!=null){engine.notice("Enter a world to capture a screenshot");return;}
        capture(client,engine);
    }

    // The packaged-client trial awaits this exact write, never an older gallery file.
    static CompletableFuture<Path> capture(Minecraft client,ReplayEngine engine) {
        if(!busy.compareAndSet(false,true)){
            engine.notice("Finishing a screenshot");
            return CompletableFuture.failedFuture(new IllegalStateException("Screenshot already in progress"));
        }
        var saved=new CompletableFuture<Path>();
        var cfg=engine.settings();
        var name="VClip-"+LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd-HH-mm-ss"));
        try {
            Pictures.check(client.getWindow().getWidth(),client.getWindow().getHeight());
            Screenshot.takeScreenshot(client.getMainRenderTarget(),image->{
                try{
                    writer.execute(()->{
                        try(image){
                            int w=image.getWidth(),h=image.getHeight();
                            Pictures.check(w,h);
                            var pixels=new BufferedImage(w,h,BufferedImage.TYPE_INT_RGB);
                            pixels.setRGB(0,0,w,h,image.getPixels(),0,w);
                            var path=Pictures.save(Pictures.fit(pixels,cfg.shotEdge),engine.library.shots(cfg),name,
                                    cfg.shotFormat.equals("png")?0:cfg.jpegQuality);
                            engine.library.refresh(engine.settings());
                            engine.notice("Screenshot saved · "+path.getFileName());
                            saved.complete(path);
                        }catch(Exception | LinkageError e){failure(engine,e,saved);}
                        finally{busy.set(false);}
                    });
                }catch(RejectedExecutionException e){image.close();busy.set(false);failure(engine,e,saved);}
            });
        }catch(Exception | LinkageError e){busy.set(false);failure(engine,e,saved);}
        return saved;
    }
    private static void failure(ReplayEngine engine,Throwable e,CompletableFuture<Path> saved){
        saved.completeExceptionally(e);
        System.getLogger("VClip").log(System.Logger.Level.WARNING,"Screenshot failed",e);
        engine.notice("Screenshot failed · "+e.getMessage());
    }
    public static void stop(){
        writer.shutdown();
        try{
            if(!writer.awaitTermination(4,TimeUnit.SECONDS))
                System.getLogger("VClip").log(System.Logger.Level.WARNING,"Screenshot still writing during shutdown");
        }catch(InterruptedException e){Thread.currentThread().interrupt();}
    }
}
