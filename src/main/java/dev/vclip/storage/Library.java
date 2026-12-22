package dev.vclip.storage;

import dev.vclip.encoder.*;
import dev.vclip.config.Settings;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import javax.imageio.ImageIO;

/** Directory and media work never runs on a GUI or render callback. */
public final class Library implements AutoCloseable {
    public record Index(Path folder, List<Storage.Entry> entries, long used, long free) {}
    public record Detail(MediaInfo info, BufferedImage image, String error) {}
    private final ThreadPoolExecutor worker = new ThreadPoolExecutor(1,1,0,TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(24), Thread.ofPlatform().daemon().name("VClip library").factory());
    private final Map<Storage.Entry,Detail> cache = Collections.synchronizedMap(new LinkedHashMap<>(64,.75f,true) {
        @Override protected boolean removeEldestEntry(Map.Entry<Storage.Entry,Detail> e){ return size()>64; }
    });
    private final Set<Storage.Entry> pending=ConcurrentHashMap.newKeySet();
    private final Consumer<String> notice;
    private final Path game;
    private volatile Tools tools;
    public volatile Index index;
    public volatile List<String> devices=List.of();

    public Library(Path game, Consumer<String> notice) {
        this.game=game;
        this.notice=notice;
        index=new Index(game.resolve("clips"),List.of(),0,-1);
    }
    public void refresh(Settings cfg) {
        execute(()->{
            Path folder=cfg.folder(game);
            List<Storage.Entry> files=Storage.scan(folder);
            long free=Files.getFileStore(folder).getUsableSpace();
            long used=files.stream().mapToLong(Storage.Entry::bytes).sum();
            index=new Index(folder,files,used,free);
            if (free<Math.max(512L<<20,3*cfg.estimate()) || (cfg.maxStorageBytes>0 && used>.9*cfg.maxStorageBytes))
                notice.accept("Storage nearly full");
            try {
                Tools found=Tools.find(cfg,game);
                if (!found.equals(tools)) cache.clear();
                tools=found;
            } catch (IOException missing) { tools=null; notice.accept(missing.getMessage()); }
        });
    }
    public void inputs() { execute(()->devices=dev.vclip.audio.AudioHistory.devices()); }
    public void delete(Settings cfg, Storage.Entry file) {
        execute(()->{
            Storage.delete(cfg.folder(game),file);
            cache.remove(file);
            refresh(cfg);
            notice.accept("Clip deleted");
        });
    }
    public void open(Path p) {
        execute(()->{
            if (!Files.exists(p)) throw new IOException("File no longer exists");
            String os=System.getProperty("os.name");
            new ProcessBuilder(os.startsWith("Windows") ? "explorer.exe" :
                    os.startsWith("Mac") ? "open" : "xdg-open",p.toAbsolutePath().toString()).start();
        });
    }
    public Detail detail(Storage.Entry file) {
        Detail detail=cache.get(file);
        Tools current=tools;
        if (detail==null && current!=null && worker.getQueue().size()<10 && pending.add(file)) {
            execute(()->{
                MediaInfo info=null;
                try {
                    info=MediaInfo.probe(current,file.path());
                    Path png=Files.createTempFile("vclip-preview-", ".png");
                    try {
                        Processes.run(List.of(current.ffmpeg(),"-nostdin","-v","error","-y","-threads","1",
                            "-protocol_whitelist","file","-ss",""+Math.min(.4,info.duration()/3),"-f","mov",
                            "-i",file.path().toString(),"-frames:v","1","-vf",
                            "scale=288:162:force_original_aspect_ratio=decrease,pad=288:162:(ow-iw)/2:(oh-ih)/2",png.toString()),12);
                        cache.put(file,new Detail(info,ImageIO.read(png.toFile()),null));
                    } finally { Files.deleteIfExists(png); }
                } catch (IOException e) {
                    cache.put(file,new Detail(info,null,e.getMessage()));
                    System.getLogger("VClip").log(System.Logger.Level.WARNING,"Preview failed for "+file.name(),e);
                } finally { pending.remove(file); }
            });
        }
        return detail;
    }
    @FunctionalInterface private interface Work { void run() throws Exception; }
    private void execute(Work work) {
        try {
            worker.execute(()->{
                try { work.run(); }
                catch (InterruptedException e) { Thread.currentThread().interrupt(); }
                catch (Exception e) {
                    System.getLogger("VClip").log(System.Logger.Level.WARNING,"Library operation failed",e);
                    notice.accept("Library: "+e.getMessage());
                }
            });
        } catch (RejectedExecutionException e) { notice.accept("Library busy"); }
    }
    public void close() { worker.shutdownNow(); }
}
