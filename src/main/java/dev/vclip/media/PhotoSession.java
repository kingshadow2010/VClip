package dev.vclip.media;

import dev.vclip.storage.*;
import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

/** UI owns the command list. The worker sees immutable snapshots and coalesces preview requests. */
public final class PhotoSession implements AutoCloseable {
    public final Storage.Entry original;
    public volatile Pictures.Decoded preview,before;
    public volatile String error="",output="";
    public volatile boolean saving,loading;
    private volatile long revision;
    private volatile List<Photo.Edit> saved=List.of();
    private final Library library;
    public volatile String name;
    private final String recovery="Recovery "+UUID.randomUUID();
    private final ScheduledThreadPoolExecutor files=new ScheduledThreadPoolExecutor(1,
            Thread.ofPlatform().daemon().name("VClip photo project").factory());
    private ScheduledFuture<?> pending;
    private final ArrayList<Photo.Edit> history=new ArrayList<>();
    private int cursor;
    private final ThreadPoolExecutor worker=new ThreadPoolExecutor(1,1,0,TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(1),Thread.ofPlatform().daemon().name("VClip photo").factory());
    public PhotoSession(Storage.Entry original){
        this(original,null,null,List.of());
    }
    public PhotoSession(Storage.Entry original,Library library,String name,List<Photo.Edit> commands){
        this.original=original;
        this.library=library;
        this.name=name;
        saved=List.copyOf(commands);
        history.addAll(commands);
        cursor=history.size();
        files.setRemoveOnCancelPolicy(true);
        request();
    }
    public boolean changed(){return !saved.equals(history.subList(0,cursor));}
    public boolean undoable(){return cursor>0&&!saving;}
    public boolean redoable(){return cursor<history.size()&&!saving;}
    public void undo(){if(undoable()){cursor--;revision++;request();}}
    public void redo(){if(redoable()){cursor++;revision++;request();}}
    public void add(Photo.Edit edit){
        if(saving)return;
        if(cursor>=128){error="128 operations reached · export a copy to continue";return;}
        history.subList(cursor,history.size()).clear();
        history.add(edit);cursor++;revision++;request();
    }
    private void verify()throws IOException{
        if(!original.equals(Catalog.inspect(original.path())))throw new IOException("Original changed or moved");
    }
    private void request(){
        var commands=List.copyOf(history.subList(0,cursor));
        long id=revision;
        if(library!=null&&id>0){
            if(pending!=null)pending.cancel(false);
            pending=files.schedule(()->{
                try{
                    var store=library.projects();
                    if(commands.equals(saved))store.photos().clearRecovery(recovery);
                    else store.writePhoto(recovery,PhotoProject.capture(original,commands,library.media),true);
                }catch(Exception e){failed(e);}
            },750,TimeUnit.MILLISECONDS);
        }
        loading=true;error="";
        worker.getQueue().clear();
        worker.execute(()->{
            try{
                verify();
                if(before==null)before=Pictures.read(original.path(),1280);
                var frame=Photo.render(before,commands,1280);
                if(revision==id)preview=frame;
            }catch(InterruptedException e){Thread.currentThread().interrupt();}
            catch(Exception e){if(revision==id)failed(e);}
            finally{if(revision==id)loading=false;}
        });
    }
    private void failed(Exception e){
        error=Objects.toString(e.getMessage(),e.getClass().getSimpleName());
        System.getLogger("VClip").log(System.Logger.Level.WARNING,"Photo processing failed",e);
    }
    public boolean hasArtwork(){return history.subList(0,cursor).stream().anyMatch(Photo::artwork);}
    public void export(Path folder,int jpeg,Consumer<Path> done){export(folder,jpeg,false,done);}
    public void export(Path folder,int jpeg,boolean graphics,Consumer<Path> done){
        if(saving||loading||preview==null)return;
        var commands=List.copyOf(history.subList(0,cursor));
        saving=true;error="";
        worker.execute(()->{
            try{
                verify();
                var source=Pictures.read(original.path(),8192);
                var full=graphics?Photo.graphics(source,commands):Photo.render(source,commands,8192);
                if(Thread.interrupted())throw new InterruptedException();
                String name=original.name();
                Path output=Pictures.save(full.pixels(),folder,name.substring(0,name.lastIndexOf('.'))+(graphics?"-overlay":"-edit"),graphics?0:jpeg);
                this.output="Saved · "+output.getFileName();
                if(library==null)saved=commands;
                done.accept(output);
            }catch(InterruptedException e){Thread.currentThread().interrupt();}
            catch(Exception e){failed(e);}
            finally{saving=false;}
        });
    }
    public void saveProject(String target,boolean replace,Runnable done){
        if(saving||loading||library==null)return;
        dev.vclip.edit.Projects.validate(target);
        if(target.startsWith("Recovery "))throw new IllegalArgumentException("Choose a name outside Recovery");
        var commands=List.copyOf(history.subList(0,cursor));
        saving=true;error="";
        files.execute(()->{
            try{
                var store=library.projects();
                store.writePhoto(target,PhotoProject.capture(original,commands,library.media),replace);
                name=target;saved=commands;output="Saved · "+target;
                store.photos().clearRecovery(recovery);
                done.run();
            }catch(Exception e){failed(e);}
            finally{saving=false;}
        });
    }
    public void close(){worker.shutdownNow();files.shutdown();}
}
