package dev.vclip.storage;

import dev.vclip.encoder.*;
import dev.vclip.media.Pictures;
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
    public record Detail(MediaInfo info, BufferedImage image, String error, String badge) {
        public Detail(MediaInfo info, BufferedImage image, String error) { this(info, image, error, "Clip"); }
    }
    private final ThreadPoolExecutor worker = new ThreadPoolExecutor(1,1,0,TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(24), Thread.ofPlatform().daemon().name("VClip library").factory());
    private final Map<Storage.Entry,Detail> cache = Collections.synchronizedMap(new LinkedHashMap<>(64,.75f,true) {
        @Override protected boolean removeEldestEntry(Map.Entry<Storage.Entry,Detail> e){ return size()>32; }
    });
    private final Set<Storage.Entry> pending=ConcurrentHashMap.newKeySet();
    private final Consumer<String> notice;
    private final Path game;
    private volatile Tools tools;
    public volatile Workspace workspace=Workspace.DEFAULT;
    public volatile List<Storage.Entry> favorites=List.of();
    private void refreshFavorites(){
        favorites=workspace.favorites().isEmpty()?List.of():media.stream().filter(workspace::starred).toList();
    }
    public record Activity(long at,String label,String file){}
    public record Usage(long video,long images,long projects,List<Activity> activity){
        public long total(){return video+images+projects;}
    }
    public volatile Usage usage=new Usage(0,0,0,List.of());
    private final Deque<Activity> renames=new ArrayDeque<>();
    private Path preferences(){return game.resolve("config/vclip-workspace.properties");}
    private void update(Workspace next)throws IOException{
        if(!workspace.equals(next)){next.write(preferences());workspace=next;refreshFavorites();}
    }
    public void customize(String action){execute(()->update(workspace.layout(action)));}
    public void favorite(List<Storage.Entry> entries,boolean add){
        var files=List.copyOf(entries);
        execute(()->update(workspace.star(files,add)));
    }
    private void summarize(Path destination)throws IOException{
        long video=0,images=0,projects=0;
        var events=new ArrayList<>(renames);
        for(var e:media){
            boolean image=Catalog.still(e.path());
            if(image)images+=e.bytes();else video+=e.bytes();
            if(events.size()<12)events.add(new Activity(e.created(),destination.equals(e.path().getParent())?
                "Exported":image?"Screenshot":e.badge()+" saved",e.name()));
        }
        for(var folder:List.of(projects().folder(),projects().photos().folder())){
            if(!Files.isDirectory(folder))continue;
            try(var paths=Files.newDirectoryStream(folder,"*.vclip")){
                for(var path:paths){
                    if(!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS))continue;
                    projects+=Files.size(path);
                    events.add(new Activity(Files.getLastModifiedTime(path).toMillis(),"Project saved",path.getFileName().toString()));
                }
            }
        }
        usage=new Usage(video,images,projects,events.stream().sorted(Comparator.comparingLong(Activity::at).reversed()).limit(8).toList());
    }
    public void website(String url){
        execute(()->{
            String os=System.getProperty("os.name");
            new ProcessBuilder(os.startsWith("Windows")?"explorer.exe":os.startsWith("Mac")?"open":"xdg-open",url).start();
        });
    }
    public Tools tools(){return tools;}
    public dev.vclip.edit.Projects projects(){return new dev.vclip.edit.Projects(game.resolve("vclip/projects"));}
    public volatile List<String> recent=List.of(),recentPhotos=List.of();
    public volatile Index index;
    public volatile List<Storage.Entry> media=List.of();
    private volatile List<Storage.Entry> editorMedia=List.of();
    public Path audioFolder(){return projects().folder().resolve("audio").toAbsolutePath().normalize();}
    public List<Storage.Entry> editorMedia(){return editorMedia;}
    // Shared by the library worker and project I/O. The screen only reads immutable snapshots.
    public synchronized List<Storage.Entry> scanAudio()throws IOException{
        var sounds=dev.vclip.edit.SoundFiles.list(audioFolder());
        if(sounds.isEmpty())editorMedia=media;
        else{
            var all=new ArrayList<>(media);
            all.addAll(sounds);
            editorMedia=List.copyOf(all);
        }
        return sounds;
    }
    public record Shelves(List<Storage.Entry> images,List<Storage.Entry> exports){}
    public volatile Shelves shelves=new Shelves(List.of(),List.of());
    public volatile List<Storage.Entry> filtered=List.of();
    private final java.util.concurrent.atomic.AtomicLong revision=new java.util.concurrent.atomic.AtomicLong();
    private final ThreadPoolExecutor previews=new ThreadPoolExecutor(1,1,15,TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(16),Thread.ofPlatform().daemon().name("VClip preview").factory());
    public Path shots(Settings cfg){return game.resolve(cfg.screenshotDirectory).toAbsolutePath().normalize();}
    public Path exports(Settings cfg){return game.resolve(cfg.exportDirectory).toAbsolutePath().normalize();}
    private List<Path> roots(Settings cfg){return List.of(cfg.folder(game),shots(cfg),exports(cfg));}
    public void search(Settings cfg,String query,String order,String kind){
        long id=revision.incrementAndGet();
        var files=media;
        if(query.isEmpty()&&order.equals("Newest first")&&kind.equals("All media")){
            filtered=files;
            return;
        }
        filtered=List.of();
        execute(()->{
            if(revision.get()!=id)return;
            var result=Catalog.search(files,query,order,kind,exports(cfg));
            if(kind.equals("Favorites"))result=result.stream().filter(workspace::starred).toList();
            if(revision.get()==id)filtered=result;
        });
    }
    public volatile List<String> devices=List.of();

    public Library(Path game, Consumer<String> notice) {
        this.game=game;
        previews.allowCoreThreadTimeOut(true);
        this.notice=notice;
        index=new Index(game.resolve("clips"),List.of(),0,-1);
        execute(()->workspace=Workspace.read(preferences()));
    }
    public void refresh(Settings cfg) {
        execute(()->{
            Path folder=cfg.folder(game);
            List<Storage.Entry> files=Storage.scan(folder);
            long free=Files.getFileStore(folder).getUsableSpace();
            long used=files.stream().mapToLong(Storage.Entry::bytes).sum();
            try{media=Catalog.collect(files,shots(cfg),exports(cfg));}
            catch(IOException e){media=files;notice.accept("Media folders · "+e.getMessage());}
            try{scanAudio();}
            catch(IOException failure){editorMedia=media;notice.accept("Audio folder · "+failure.getMessage());}
            // Build home collections during the directory scan, never in a render callback.
            Path destination=exports(cfg);
            refreshFavorites();
            shelves=new Shelves(media.stream().filter(e->Catalog.still(e.path())).toList(),
                media.stream().filter(e->destination.equals(e.path().getParent())).toList());
            index=new Index(folder,files,used,free);
            if (free<Math.max(512L<<20,3*cfg.estimate()) || (cfg.maxStorageBytes>0 && used>.9*cfg.maxStorageBytes))
                notice.accept("Storage nearly full");
            try {
                Tools found=Tools.find(cfg,game);
                if (!found.equals(tools)) cache.clear();
                tools=found;
            } catch (IOException missing) { if(tools!=null)cache.clear();tools=null; notice.accept(missing.getMessage()); }
            recent=projects().recent();
            recentPhotos=projects().photos().recent();
            summarize(destination);
        });
    }
    public void loadPhoto(String name,java.util.function.BiConsumer<Storage.Entry,dev.vclip.media.PhotoProject> ready){
        execute(()->{
            var photo=projects().readPhoto(name);
            ready.accept(photo.resolve(media),photo);
        });
    }
    public void loadProject(String name,Consumer<dev.vclip.edit.Cut> ready){
        execute(()->{
            var cut=projects().read(name);
            dev.vclip.edit.Projects.resolve(cut,editorMedia());
            ready.accept(cut);
        });
    }
    public void inputs() { execute(()->devices=dev.vclip.audio.AudioHistory.devices()); }
    public void delete(Settings cfg,List<Storage.Entry> items){
        var files=List.copyOf(items);
        execute(()->{
            try{
                Catalog.delete(files,roots(cfg));
                files.forEach(cache::remove);
                update(workspace.star(files,false));
                notice.accept(files.size()+" deleted");
            } finally{refresh(cfg);}
        });
    }
    public void rename(Settings cfg,Storage.Entry file,String stem){
        execute(()->{
            Catalog.rename(file,stem,roots(cfg));
            cache.remove(file);
            var name=stem+file.name().substring(file.name().lastIndexOf('.'));
            renames.addFirst(new Activity(System.currentTimeMillis(),"Renamed",name));
            if(renames.size()>6)renames.removeLast();
            try{
                if(workspace.starred(file))update(workspace.star(List.of(file),false)
                    .star(List.of(Catalog.inspect(file.path().resolveSibling(name))),true));
            }finally{refresh(cfg);}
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
        boolean picture=Catalog.still(file.path());
        if(detail==null && !picture && current==null)return new Detail(null,null,"FFmpeg unavailable");
        if(detail==null && previews.getQueue().size()<14 && pending.add(file)){
            try{previews.execute(()->{
                MediaInfo info=null;
                try {
                    if(!file.equals(Catalog.inspect(file.path())))throw new IOException("File changed");
                    if(picture){
                        var img=Pictures.read(file.path(),640);
                        info=new MediaInfo("image",img.width(),img.height(),0,false,0);
                        cache.put(file,new Detail(info,img.pixels(),null));
                        return;
                    }
                    info=MediaInfo.probe(current,file.path());
                    Path png=Files.createTempFile("vclip-preview-", ".png");
                    try {
                        Processes.run(List.of(current.ffmpeg(),"-nostdin","-v","error","-y","-threads","1",
                            "-protocol_whitelist","file","-ss",""+Math.min(.4,info.duration()/3),"-f","mov",
                            "-i",file.path().toString(),"-frames:v","1","-vf",
                            "scale=640:360:force_original_aspect_ratio=decrease:flags=lanczos",png.toString()),12);
                        cache.put(file,new Detail(info,ImageIO.read(png.toFile()),null,file.badge()));
                    } finally { Files.deleteIfExists(png); }
                } catch(InterruptedException e){ Thread.currentThread().interrupt(); }
                catch (IOException | RuntimeException e) {
                    cache.put(file,new Detail(info,null,e.getMessage()));
                    System.getLogger("VClip").log(System.Logger.Level.WARNING,"Preview failed for "+file.name(),e);
                } finally { pending.remove(file); }
            });}catch(RejectedExecutionException stopped){pending.remove(file);}
        }
        return detail;
    }
    // One demand-driven, silent storyboard. No decoder is running while the pointer is idle off a card.
    private record Preview(Storage.Entry entry,BufferedImage sheet){}
    private volatile Storage.Entry requested;
    private volatile Preview story;
    public BufferedImage storyboard(Storage.Entry file){
        var current=story;
        if(current!=null&&file.equals(current.entry()))return current.sheet();
        var t=tools;
        if(t==null||requested!=null||!previews.getQueue().isEmpty())return null;
        requested=file;
        try{previews.execute(()->{
            try{
                if(!file.equals(Catalog.inspect(file.path())))throw new IOException("Media changed");
                Path png=Files.createTempFile("vclip-strip-", ".png");
                try{
                    Processes.run(List.of(t.ffmpeg(),"-nostdin","-v","error","-y","-threads","1",
                        "-protocol_whitelist","file","-f","mov","-i",file.path().toString(),"-t","3",
                        "-vf","fps=4,scale=384:216:force_original_aspect_ratio=decrease,pad=384:216:(ow-iw)/2:(oh-ih)/2,tile=4x3",
                        "-frames:v","1",png.toString()),8);
                    story=new Preview(file,ImageIO.read(png.toFile()));
                }finally{Files.deleteIfExists(png);}
            }catch(InterruptedException e){Thread.currentThread().interrupt();}
            catch(IOException|RuntimeException e){
                story=new Preview(file,null);
                System.getLogger("VClip").log(System.Logger.Level.WARNING,"Hover preview failed",e);
            }finally{requested=null;}
        });}catch(RejectedExecutionException stopped){requested=null;}
        return null;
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
    public void close() {
        worker.shutdown();
        previews.shutdownNow();
        pending.clear();
        try {
            // A preview may still hold the last exported file open on Windows.
            if(!previews.awaitTermination(3,TimeUnit.SECONDS) || !worker.awaitTermination(2,TimeUnit.SECONDS))
                System.getLogger("VClip").log(System.Logger.Level.WARNING,"Library shutdown timed out");
        } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }
}
