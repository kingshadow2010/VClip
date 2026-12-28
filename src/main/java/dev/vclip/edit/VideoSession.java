package dev.vclip.edit;

import dev.vclip.storage.*;
import dev.vclip.encoder.Tools;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import static dev.vclip.edit.Cut.*;

/** The screen owns history. Disk and decoder workers only receive immutable snapshots. */
public final class VideoSession implements AutoCloseable {
    private final Library library;
    public final Tools tools;
    public final Monitor player;
    public final MovieExport export;
    public final History history;
    public final Waveforms waves=new Waveforms();
    public int selected;
    public long time;
    public boolean beforeGrade;
    public int resolution=640;
    private String recovery;
    public volatile String name,status="";
    private volatile Cut saved;
    public volatile boolean writing;
    private final ScheduledThreadPoolExecutor files=new ScheduledThreadPoolExecutor(1,
            Thread.ofPlatform().daemon().name("VClip project files").factory());
    private ScheduledFuture<?> pending;

    public VideoSession(Library library,Cut cut,String name){
        this(library,cut,name,new dev.vclip.config.Settings());
    }
    public VideoSession(Library library,Cut cut,String name,dev.vclip.config.Settings prefs){
        player=new Monitor(prefs);
        export=new MovieExport(prefs);
        resolution=prefs.previewEdge;
        this.library=library;
        tools=Objects.requireNonNull(library.tools(),"FFmpeg unavailable");
        history=new History(cut);
        this.name=name;
        recovery="Recovery "+UUID.randomUUID();
        if(name!=null)saved=cut;
        files.setRemoveOnCancelPolicy(true);
        preview(false);
    }
    private Compound scope;
    private Cut local;
    public boolean inside(){return scope!=null;}
    public Cut cut(){return inside()?local:history.current();}
    public void openCompound(){
        if(inside()||part()==null)return;
        var group=Compound.open(cut(),selected);
        local=group.isolate(cut());
        scope=group;
        selected=0;
        beforeGrade=false;
        seek(time-group.origin());
    }
    public void exitCompound(){
        if(!inside())return;
        var old=scope;
        scope=null;local=null;
        selected=-1;
        for(int i=0;i<cut().parts().size();i++)if(cut().parts().get(i).group()==old.id()){selected=i;break;}
        beforeGrade=false;seek(time+old.origin());
    }
    public Part part(){return selected>=0&&selected<cut().parts().size()?cut().parts().get(selected):null;}
    public boolean changed(){return saved!=history.current();}
    public void preview(boolean play){
        long end=cut().duration();
        if(play&&time>=end-cut().frame())time=0;
        player.request(tools,library.editorMedia(),beforeGrade?Grade.bypass(cut(),selected):cut(),Math.min(time,Math.max(0,end-cut().frame())),resolution,play,
                message->status=message);
    }
    public void seek(long t){
        time=Math.clamp(t,0,Math.max(cut().duration(),SECOND));
        preview(false);
    }
    public void apply(Cut next){
        if(inside()){
            try{history.apply(scope.embed(history.current(),next));}
            catch(IllegalArgumentException conflict){
                selected=Math.clamp(selected,-1,local.parts().size()-1);
                status="Parent timeline · "+conflict.getMessage();return;
            }
            local=next;
            if(next.parts().isEmpty())exitCompound();
        }else history.apply(next);
        update();
    }
    public void undo(boolean back){
        if(inside())exitCompound();
        boolean empty=cut().parts().isEmpty();
        history.step(back);
        if(empty&&!cut().parts().isEmpty())selected=0;
        update();
    }
    private void update(){
        beforeGrade=false;
        status="";
        selected=Math.clamp(selected,-1,cut().parts().size()-1);
        seek(time);
        if(pending!=null)pending.cancel(false);
        Cut snapshot=history.current();
        pending=files.schedule(()->{
            try{
                if(snapshot==saved)library.projects().clearRecovery(recovery);
                else library.projects().write(recovery,snapshot,true);
            }
            catch(Exception e){report("Autosave failed",e);}
        },750,TimeUnit.MILLISECONDS);
    }
    private void report(String title,Exception e){
        status=title+" · "+e.getMessage();
        System.getLogger("VClip").log(System.Logger.Level.WARNING,status,e);
    }
    public void save(String target,boolean replace,Runnable done){
        if(writing)return;
        Projects.validate(target);
        if(target.startsWith("Recovery ")&&!replace)throw new IllegalArgumentException("Reserved recovery name");
        var snapshot=history.current();
        writing=true;
        files.execute(()->{
            try{
                library.projects().write(target,snapshot,replace);
                name=target;saved=snapshot;
                library.projects().clearRecovery(recovery);
                status="Saved · "+target;
                done.run();
            }catch(Exception e){report("Project save failed",e);}
            finally{writing=false;}
        });
    }
    /** Serialize inspector file requests with project I/O. Only the UI thread applies edits. */
    private volatile Runnable result;
    private boolean reading;
    public <T> void inspect(Callable<T> work,Consumer<T> apply){
        if(reading)return;
        reading=true;
        status="Reading local files…";
        files.execute(()->{
            try{
                T value=work.call();
                result=()->{status="";apply.accept(value);};
            }catch(Exception e){result=()->report("Cannot load file",e);}
        });
    }
    private VoiceTake mic;
    private volatile Runnable voiceResult;
    public boolean voicing(){return mic!=null;}
    public String voiceMeter(){return mic==null?"":mic.meter();}
    public void stopVoice(){if(mic!=null)mic.stop();}
    public void addSound(Source source,int lane,long start){
        try{
            var part=new Part(source,lane,start,0,source.duration(),Map.of());
            var next=cut().replace(-1,part);
            selected=next.parts().indexOf(part);
            apply(next);
            status="Audio added · "+laneName(lane);
        }catch(IllegalArgumentException ex){
            status=ex.getMessage()+" · file available under Add audio";
        }
    }
    public void recordVoice(String device,int lane,long start){
        if(voicing())return;
        var timeline=cut();
        if(start>=LIMIT||video(lane)||timeline.tracks().get(lane).locked())
            throw new IllegalArgumentException("Choose an unlocked audio lane and a valid start");
        long end=LIMIT;
        for(var p:timeline.parts()){
            if(p.lane()!=lane||p.end()<=start)continue;
            if(p.start()<=start)throw new IllegalArgumentException("Move to an empty part of this lane");
            end=Math.min(end,p.start());
        }
        long length=end-start;
        player.stop();
        var task=new VoiceTake();
        mic=task;
        Thread.ofPlatform().daemon().name("VClip voice take").start(()->{
            try{
                var path=task.record(library.audioFolder(),device,length);
                var entry=library.scanAudio().stream().filter(e->e.path().equals(path)).findFirst().orElseThrow();
                var source=SoundFiles.probe(tools,entry);
                voiceResult=()->{
                    if(cut()!=timeline)status="Timeline changed · recording saved under Add audio";
                    else addSound(source,lane,start);
                };
            }catch(Exception failure){voiceResult=()->report("Voice-over failed",failure);}
        });
    }
    public boolean ready(){return voiceResult!=null||result!=null||trackingResult!=null;}
    public void receive(){
        Runnable recorded=voiceResult;
        if(recorded!=null){
            voiceResult=null;mic=null;
            recorded.run();
        }
        Runnable applyTracking=trackingResult;
        if(applyTracking!=null){
            trackingResult=null;tracker=null;
            applyTracking.run();
        }
        Runnable action=result;
        if(action!=null){
            result=null;
            reading=false;
            action.run();
        }
    }
    private MaskTracker tracker;
    public boolean tracking(){return tracker!=null;}
    public int tracked(){return tracker==null?0:tracker.percent;}
    public void cancelTracking(){if(tracker!=null)tracker.cancel();}
    public void trackMask(boolean backward){
        if(tracker!=null||part()==null)return;
        var task=new MaskTracker();
        var original=cut();
        var clip=part();
        int index=selected;
        var media=List.copyOf(library.editorMedia());
        player.stop();
        tracker=task;
        Thread.ofPlatform().daemon().name("VClip mask tracking").start(()->{
            try{
                var tracked=task.track(tools,media,original,clip,backward);
                trackingResult=()->{
                    if(task.cancelled())status="Tracking cancelled";
                    else if(cut()!=original)status="Timeline changed · tracking discarded";
                    else try{
                        apply(original.replace(index,tracked));
                        status="Tracking applied · adjust mask X/Y keyframes to correct";
                    }catch(IllegalArgumentException failure){report("Tracking failed",failure);}
                };
            }catch(Exception failure){
                trackingResult=()->{
                    if(task.cancelled())status="Tracking cancelled";
                    else report("Tracking failed",failure);
                };
            }
        });
    }
    private volatile Runnable trackingResult;
    public void close(){
        stopVoice();
        cancelTracking();
        waves.close();
        player.close();
        export.close();
        files.shutdown();
    }
}
