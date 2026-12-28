package dev.vclip.audio;

import dev.vclip.buffer.ReplayRing.Snapshot;
import dev.vclip.capture.Timeline;
import dev.vclip.config.Settings;
import javax.sound.sampled.*;
import java.util.*;
import java.util.function.Consumer;

/** Desktop playback and explicitly enabled microphone inputs use separate APIs. */
public final class AudioHistory implements AutoCloseable {
    private static final int RATE = 48000;
    private static final AudioFormat FORMAT = new AudioFormat(RATE,16,1,true,false);
    private static final DataLine.Info INPUT = new DataLine.Info(TargetDataLine.class,FORMAT);
    private final List<Track> tracks = new ArrayList<>();
    private final Timeline clock;
    private final Consumer<String> warn;
    private volatile boolean closed;

    public static List<String> devices() {
        List<String> list = new ArrayList<>();
        for (Mixer.Info info : AudioSystem.getMixerInfo())
            if (AudioSystem.getMixer(info).isLineSupported(INPUT)) list.add(info.getName());
        return List.copyOf(list);
    }
    public AudioHistory(Settings cfg, Timeline clock, Consumer<String> warn) {
        this.clock=clock;
        this.warn=warn;
        if (cfg.game()) {
            if (System.getProperty("os.name").startsWith("Windows")) {
                Track playback=new Track(null,cfg.gameGain,cfg.clipDurationSeconds);
                tracks.add(playback);
                playback.thread.start();
            } else warn.accept("Desktop audio requires Windows");
        }
        if (cfg.mic()) start(cfg.microphone,cfg.micGain,cfg.clipDurationSeconds);
    }
    /** Called only after the user has selected microphone capture. */
    public static TargetDataLine openMicrophone(String device)throws LineUnavailableException{
        TargetDataLine line;
        if(device.isBlank())line=(TargetDataLine)AudioSystem.getLine(INPUT);
        else{
            var info=Arrays.stream(AudioSystem.getMixerInfo())
                    .filter(i->i.getName().equals(device)&&AudioSystem.getMixer(i).isLineSupported(INPUT))
                    .findFirst().orElseThrow(()->new IllegalArgumentException("Input disconnected: "+device));
            line=(TargetDataLine)AudioSystem.getMixer(info).getLine(INPUT);
        }
        try{
            line.open(FORMAT,9600);
            line.start();
            return line;
        }catch(LineUnavailableException|RuntimeException error){line.close();throw error;}
    }
    private void start(String device, int gain, int seconds) {
        try {
            var line=openMicrophone(device);
            try {
                Track track = new Track(line,gain,seconds);
                tracks.add(track);
                track.thread.start();
            } catch (Exception e) { line.close(); throw e; }
        } catch (Exception e) { warn.accept("Audio unavailable: "+e.getMessage()); }
    }
    public int active() { return (int)tracks.stream().filter(t->t.thread.isAlive()).count(); }
    public byte[] mix(Snapshot snapshot) {
        if (tracks.isEmpty()) return new byte[0];
        byte[] result=new byte[snapshot.frames()*(RATE/snapshot.fps())*2];
        boolean samples=false;
        for (Track track:tracks) samples |= track.history.mix(result,sample(snapshot.startNs()),track.gain);
        return samples ? result : new byte[0];
    }
    private static long sample(long ns) { return Math.round(ns * (RATE/1e9)); }

    private final class Track implements Runnable {
        final PcmRing history;
        final TargetDataLine line;
        final int gain;
        final Thread thread=Thread.ofPlatform().daemon().name("VClip audio").unstarted(this);
        Track(TargetDataLine line, int gain, int seconds) {
            this.line=line;
            this.gain=gain;
            history=new PcmRing((seconds+3)*RATE);
        }
        public void run() {
            if (line==null) {
                try {
                    WindowsPlayback.run(()->closed,(pcm,bytes,at)->{
                        if (!clock.paused()) history.write(pcm,bytes,sample(clock.time(at)));
                    });
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                } catch (RuntimeException | LinkageError ex) {
                    if (!closed) warn.accept("Desktop audio unavailable: "+ex.getMessage());
                }
                return;
            }
            byte[] block=new byte[1920];
            try {
                while (!closed) {
                    int bytes=line.read(block,0,block.length);
                    if (bytes<=0) break;
                    if (!clock.paused()) history.write(block,bytes,sample(clock.time(System.nanoTime()))-bytes/2);
                }
                if (!closed) warn.accept("Audio input stopped");
            } catch (RuntimeException e) {
                if (!closed) warn.accept("Audio input failed: "+e.getMessage());
            } finally { line.close(); }
        }
    }
    public void close() {
        closed=true;
        for (Track t:tracks) {
            if (t.line!=null) t.line.close();
            try { t.thread.join(500); }
            catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        }
    }
}
