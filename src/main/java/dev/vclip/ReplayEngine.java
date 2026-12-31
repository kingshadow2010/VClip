package dev.vclip;

import dev.vclip.audio.AudioHistory;
import dev.vclip.capture.Timeline;
import dev.vclip.capture.WindowCapture;
import dev.vclip.config.*;
import dev.vclip.encoder.*;
import dev.vclip.storage.*;
import java.nio.file.Path;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.function.Consumer;
import org.slf4j.*;

public final class ReplayEngine implements AutoCloseable {
    public record Live(VideoSession video, Timeline timeline, AudioHistory audio) implements AutoCloseable {
        public void close() { try { audio.close(); } finally { video.close(); } }
    }
    public record Notice(String text, long until) {}
    private static final Logger LOG=LoggerFactory.getLogger("VClip");
    private final ScheduledExecutorService control=Executors.newSingleThreadScheduledExecutor(
            Thread.ofPlatform().daemon().name("VClip control").factory());
    private final ExecutorService saves=Executors.newSingleThreadExecutor(
            Thread.ofPlatform().daemon().name("VClip save").factory());
    private final AtomicReference<AtomicBoolean> saving=new AtomicReference<>();
    private final AtomicReference<Take> manual=new AtomicReference<>();
    private final ExecutorService recorder=Executors.newSingleThreadExecutor(
            Thread.ofPlatform().daemon().name("VClip manual recording").factory());
    private final AtomicBoolean applying=new AtomicBoolean();
    private final Path game;
    private final ConfigStore files;
    public final Library library;
    private volatile Settings config=new Settings();
    private volatile Live live;
    private volatile long windowHandle;
    private volatile WindowCapture windowCapture;
    public void captureWindow(long hwnd) { windowHandle=hwnd; }
    public boolean windowMode() { return windowHandle!=0 || config.desktopCapture; }
    private volatile boolean world, closed, initialized, paused;
    private volatile String blocked="", status="Starting", diagnostics="", audioError="";
    private volatile Notice notice=new Notice("",0);
    private volatile long retryAt;
    private boolean softwareFallback;
    private int failures;
    public volatile long lastSaveMs, snapshotBytes;

    public ReplayEngine(Path game) {
        this.game=game;
        files=new ConfigStore(game,Path.of(System.getProperty("user.home")));
        library=new Library(game,this::notice);
        control.execute(()->{
            try { config=files.load(); }
            catch (Exception e) {
                config.recordingEnabled=false;
                error("Settings invalid. Original kept",e);
            }
            initialized=true;
            library.refresh(config);
        });
        control.scheduleWithFixedDelay(this::reconcile,100,200,TimeUnit.MILLISECONDS);
    }
    public Settings settings(){ return config; }
    public Live live(){ return live; }
    public boolean saving(){ return saving.get()!=null; }
    public boolean applying(){ return applying.get(); }
    public Notice notice(){ return notice; }
    public String diagnostics(){ return diagnostics; }
    public String audioError(){ return audioError; }
    public String status(){
        if (!blocked.isEmpty()) return blocked;
        if (!config.recordingEnabled) return "Disabled";
        if (!world) return "Waiting for world";
        if (live!=null && paused) return "Paused";
        var source=windowCapture;
        if(source!=null && source.idleDesktop()) return "No updates";
        return status;
    }
    public void notice(String message){
        notice=new Notice(message,System.nanoTime()+config.noticeSeconds*1_000_000_000L);
        LOG.info("{}",message);
    }
    private void error(String context, Exception e){
        diagnostics=context+": "+e.getMessage();
        LOG.error(context,e);
        notice(diagnostics);
    }
    public void world(boolean inGame,boolean pause){
        world=inGame;
        paused=pause;
        Live l=live;
        if(l!=null) l.timeline.pause(pause,System.nanoTime());
    }
    public void block(String reason){
        if (!blocked.equals(reason)) {
            blocked=reason;
            diagnostics=reason;
            notice(reason);
        }
    }
    public void disconnect(){
        world(false,true);
        if(closed) return;
        control.execute(()->{
            retryAt=0;
            softwareFallback=false;
            failures=0;
            stop();
        });
    }
    public void retry(){
        control.execute(()->{
            blocked="";
            softwareFallback=false;
            retryAt=0;
            failures=0;
            stop();
            library.refresh(config);
        });
    }
    public void apply(Settings draft){
        apply(draft,()->{});
    }
    public void apply(Settings draft,Runnable onFailure){
        Settings next=draft.copy().validate();
        if (!initialized || !applying.compareAndSet(false,true)) {notice("Settings busy");onFailure.run();return;}
        control.execute(()->{
            try {
                ConfigStore.write(files.file,next);
                boolean restart=!next.captureKey().equals(config.captureKey());
                if (restart) {
                    stop();
                    retryAt=0;
                    softwareFallback=false;
                    failures=0;
                }
                config=next;
                library.refresh(config);
                notice("Settings saved");
            } catch (Exception e) {error("Could not save settings",e);onFailure.run();}
            finally {applying.set(false);}
        });
    }
    public void transfer(boolean export,Consumer<Settings> imported){
        control.execute(()->{
            try {
                if (export) {
                    ConfigStore.write(files.transfer,config);
                    notice("Exported config/vclip-transfer.json");
                } else {
                    Settings draft=ConfigStore.read(files.transfer);
                    draft.cleanup=false;
                    draft.audioMode="off";
                    draft.ffmpeg=config.ffmpeg;
                    imported.accept(draft);
                }
            } catch (Exception e) {error("Configuration transfer failed",e);}
        });
    }

    private void reconcile(){
        if(closed) return;
        try {
            if(!world || !config.recordingEnabled || !blocked.isEmpty()) { stop(); return; }

            if(live!=null){
                String problem=live.video.error();
                if(problem!=null && !paused) {
                    VideoSession failed=live.video;
                    LOG.warn("Encoder {} at {} FPS failed after {} frames ({} held slots): {}",
                            failed.codec, failed.cfg.fps, failed.submitted(), failed.held(), problem);
                    if (!failed.codec.equals("libx264")) {
                        softwareFallback=true;
                        stop();
                        retryAt=0;
                        status="Recovering";
                        diagnostics=problem;
                        notice("Restarting replay with software at "+config.fps+" FPS");
                        return;
                    }
                    throw new IllegalStateException(problem);
                }
                // Release the OS display source on pause. Keep the compressed ring for saving in Studio.
                if (paused && config.desktopCapture && windowCapture!=null) {
                    windowCapture.close();
                    windowCapture=null;
                }
                if (windowMode() && !paused) {
                    String failure=windowCapture==null?null:windowCapture.error();
                    if(windowCapture!=null && (!windowCapture.targets(windowHandle) || failure!=null)) {
                        boolean noDevice=WindowCapture.deviceUnavailable(failure);
                        diagnostics=failure==null?"Window handle changed":failure;
                        LOG.warn("Reopening Windows capture: {}",diagnostics);
                        boolean idle=windowCapture.idleDesktop();
                        status=noDevice?"D3D11 unavailable":idle?"No updates":"Reconnecting";
                        windowCapture.close();
                        windowCapture=null;
                        // A missing D3D11 device is independent of the video encoder. Don't
                        // relaunch FFmpeg every second or switch the user's capture source.
                        retryAt=System.nanoTime()+(noDevice?30:1)*1_000_000_000L;
                        if(noDevice) notice("D3D11 unavailable · check the graphics driver or Windows session");
                        else if(!idle) notice(config.desktopCapture?"Desktop unavailable · check FFmpeg gfxcapture in Settings":"Reconnecting window capture");
                    }
                    if(windowCapture==null && System.nanoTime()>=retryAt) {
                        try {
                            windowCapture=new WindowCapture(windowHandle,live.video,live.timeline);
                        } catch(java.io.IOException ex) {
                            retryAt=System.nanoTime()+5_000_000_000L;
                            error(config.desktopCapture?"Retrying desktop capture":"Retrying window capture",ex);
                        }
                    }
                }
                if(live.video.ring.seconds()>0 && !status.equals("Active")
                        && (!windowMode() || windowCapture!=null && windowCapture.hasFrame())) {
                    boolean resumed=status.equals("No updates");
                    status="Active";
                    if(!resumed) notice((config.desktopCapture?"Desktop capture started · ":"Replay buffer started · ")+live.video.codec+" · "+live.video.cfg.fps+" FPS");
                }
                if(live.video.ring.count()>live.video.cfg.fps*10L) failures=0;
                return;
            }
            if(System.nanoTime()<retryAt || paused) return;
            status="Testing encoders";
            Tools tools=Tools.find(config,game);
            Settings profile=config;
            String codec=tools.select(profile,softwareFallback,s->{
                diagnostics=s;
                if(config.verbose) LOG.info("{}",s);
            });
            if (closed || !world || paused) return;
            diagnostics=codec.equals("libx264") && !config.encoderType.equals("software") ?
                "Hardware unavailable · using libx264" : "Encoder ready · "+codec;
            Timeline clock=new Timeline();
            VideoSession session=new VideoSession(profile,tools,codec,windowMode());
            try {
                audioError="";
                if(windowMode()) windowCapture=new WindowCapture(windowHandle,session,clock);
                AudioHistory audio=new AudioHistory(profile,clock,s->{ audioError=s; notice(s); });
                live=new Live(session,clock,audio);
                clock.pause(paused,System.nanoTime());
                status="Warming up";
                LOG.info("Started {} {}x{} {}fps {} kbps",codec,profile.width(),profile.height(),profile.fps,profile.kbps());
            } catch (Exception e) {session.close(); throw e;}
        } catch (InterruptedException e) {Thread.currentThread().interrupt();}
        catch (Exception e) {
            stop();
            status="Encoder error";
            retryAt=System.nanoTime()+Math.min(60,3L<<Math.min(5,failures++))*1_000_000_000L;
            error("Replay unavailable",e);
        }
    }

    private void stop(){
        Live old=live;
        live=null;
        var current=manual.get();
        if(current!=null)current.stop();
        if(windowCapture!=null){windowCapture.close();windowCapture=null;}
        if(old!=null) {old.close(); notice("Replay buffer stopped");}
        status="Idle";
    }
    public Take take(){return manual.get();}
    public void toggleTake(){
        var running=manual.get();
        if(running!=null){
            running.stop();
            notice("Finalizing recording…");
            return;
        }
        Live session=live;
        if(closed||paused||session==null||session.video.origin()==0){
            notice("Start replay and wait for active capture first");return;
        }
        var cfg=session.video.cfg;
        var take=new Take(session.video,session.audio,cfg,session.timeline.time(System.nanoTime()));
        if(!manual.compareAndSet(null,take))return;
        session.video.record(take);
        if(live!=session||closed){
            session.video.record(null);manual.compareAndSet(take,null);return;
        }
        notice("Recording · waiting for next keyframe");
        try{
            recorder.execute(()->{
                try{
                    var entry=take.finish(cfg.folder(game));
                    notice("Recording saved · "+entry.name());
                    library.refresh(config);
                }catch(Exception failure){error("Recording stopped",failure);}
                finally{session.video.record(null);manual.compareAndSet(take,null);}
            });
        }catch(RejectedExecutionException rejected){
            session.video.record(null);manual.compareAndSet(take,null);
            error("Cannot start recording",rejected);
        }
    }
    public void cancel(){
        AtomicBoolean token=saving.get();
        if(token!=null) token.set(true);
    }
    public void save(){
        Settings cfg=config;
        Live active=live;
        if(active==null || active.video.ring.seconds()==0){notice("No frames ready · "+status());return;}
        AtomicBoolean cancel=new AtomicBoolean();
        if(!saving.compareAndSet(null,cancel)){notice("Already saving a clip");return;}
        if(!cfg.captureKey().equals(active.video.cfg.captureKey())) cfg=active.video.cfg;
        final Settings target=cfg;
        long requested=active.timeline.time(System.nanoTime());
        boolean frozen=paused;
        notice("Saving clip…");
        saves.execute(()->{
            long start=System.nanoTime();
            try {
                var clip=active.video.snapshot(requested,frozen);
                byte[] pcm=active.audio.mix(clip);
                snapshotBytes=clip.bytes()+pcm.length;
                var entry=Muxer.save(active.video.tools,target,target.folder(game),clip,pcm,cancel);
                if(target.resetAfterSave) active.video.ring.saved(clip);
                lastSaveMs=(System.nanoTime()-start)/1000000;
                LOG.info("Saved {} pictures, {} held slots ({}s, {} bytes) in {} ms",
                        clip.pictures(), clip.frames() - clip.pictures(), clip.seconds(), entry.bytes(), lastSaveMs);
                notice("Clip saved · "+entry.name()+(target.audioTracks()>0 && pcm.length==0 ? " · video only" : ""));
                library.refresh(config);
            } catch(Exception ex){
                if(cancel.get()) notice("Save cancelled");
                else error("Clip failed",ex);
            } finally {snapshotBytes=0;saving.set(null);}
        });
    }
    public void close(){
        closed=true;
        control.execute(this::stop);
        control.shutdown();
        saves.shutdown();
        recorder.shutdown();
        try {
            if(!control.awaitTermination(4,TimeUnit.SECONDS)) {control.shutdownNow(); stop();}
            if(!recorder.awaitTermination(15,TimeUnit.SECONDS)){
                var take=manual.get();
                if(take!=null)take.cancel();
                recorder.shutdownNow();
                recorder.awaitTermination(2,TimeUnit.SECONDS);
            }
            if(!saves.awaitTermination(12,TimeUnit.SECONDS)) {cancel(); saves.shutdownNow(); saves.awaitTermination(2,TimeUnit.SECONDS);}
        } catch(InterruptedException e){ Thread.currentThread().interrupt(); cancel(); }
        finally {library.close();}
    }
}
