package dev.vclip.gui;

import dev.vclip.edit.*;
import dev.vclip.storage.Storage;
import java.util.*;
import static dev.vclip.edit.Cut.*;
import static dev.vclip.gui.Canvas.*;

/** Timeline positions are projected to screen coordinates only for hit testing and rendering. */
final class TimelinePane {
    private final Studio ui;
    private final VideoSession session;
    private static final int LEFT=132,ROW=36;
    private long origin,span,ghost;
    private int bank;
    private String tool="Select";
    private final Set<Integer> picked=new LinkedHashSet<>();
    private Cut selection;
    private void sync(){
        if(selection!=session.cut()||!picked.contains(session.selected)){
            selection=session.cut();
            picked.clear();
            if(session.part()!=null)picked.addAll(selection.members(session.selected));
        }
    }
    private void pick(int index,boolean multi){
        sync();
        if(session.beforeGrade&&(index!=session.selected||multi)){
            session.beforeGrade=false;
            session.preview(false);
        }
        var linked=selection.members(index);
        if(multi&&picked.contains(index)){
            picked.removeAll(linked);
            session.selected=picked.stream().findFirst().orElse(-1);
            return;
        }
        if(!multi&&!picked.contains(index))picked.clear();
        picked.addAll(linked);
        session.selected=index;
    }
    void action(String action){
        sync();
        try{
            switch(action){
                case "Make compound"->{
                    session.apply(Compound.create(selection,picked));
                    tool="Select";
                }
                case "Edit compound"->{session.openCompound();tool="Select";origin=0;}
                case "Parent timeline"->{session.exitCompound();tool="Select";origin=0;}
                case "Group","Ungroup"->{
                    session.apply(selection.link(picked,action.equals("Group")));
                    tool="Select";
                }
                case "Delete"->{if(!picked.isEmpty())session.apply(selection.remove(picked));}
                case "Select","Multi","Blade"->{
                    tool=action;
                    if(!tool.equals("Multi")){selection=null;sync();}
                }
            }
        }catch(IllegalArgumentException e){session.status=e.getMessage();}
    }
    void buttons(int y){
        sync();
        ui.button(tool+(picked.size()>1?"  ·  "+picked.size():""),132,y,108,32,!tool.equals("Select"),()->{
            var choices=new ArrayList<>(List.of("Select","Multi","Blade"));
            if(session.inside())choices.add("Parent timeline");
            else if(Compound.member(session.part()))choices.add("Edit compound");
            else if(picked.size()>1){
                choices.add("Group");
                if(picked.stream().allMatch(i->selection.parts().get(i).group()==0))choices.add("Make compound");
            }
            if(picked.stream().anyMatch(i->selection.parts().get(i).group()!=0))choices.add("Ungroup");
            if(!picked.isEmpty())choices.add("Delete");
            ui.choose("Timeline tools   /   "+picked.size()+" selected",choices,tool,this::action);
        });
    }
    private void press(int index,Part p){
        armed=moved=false;
        session.player.stop();
        if(tool.equals("Blade")){
            long cut=session.cut().nearest(origin+ticks(ui.clickX-LEFT));
            try{
                var next=session.cut().split(index,cut);
                session.selected=index+1;
                session.time=cut;
                session.apply(next);
            }catch(IllegalArgumentException e){session.status=e.getMessage();}
            return;
        }
        pick(index,tool.equals("Multi"));
        if(!picked.contains(index))return;
        press=ui.clickX;dragX=press-x(p.start());
        armed=true;
    }
    private int top,press,dragLane,dragX;
    private boolean snap=true,armed,moved;
    TimelinePane(Studio ui,VideoSession session){
        this.ui=ui;this.session=session;
        span=Math.max(5*SECOND,session.cut().duration()*11/10);
    }
    private int width(){return ui.W-LEFT-20;}
    private int x(long time){return LEFT+(int)Math.round((time-origin)*(double)width()/span);}
    private long ticks(int dx){return Math.round(dx*(double)span/width());}
    void scroll(double d){
        origin=Math.clamp(origin+(d<0?1:-1)*span/5,0,Math.max(0,session.cut().duration()-span/2));
        ui.dirty=true;
    }
    void zoom(boolean more){
        span=Math.clamp(more?span/2:span*2,SECOND,2*LIMIT);
        origin=Math.max(0,session.time-span/2);
    }
    void follow(){
        if(session.time<origin||session.time>=origin+span)origin=Math.max(0,session.time-span/4);
    }
    private long position(int px,int ignore){
        long time=Math.clamp(origin+ticks(px-LEFT),0,LIMIT);
        return session.cut().snap(time,snap?ticks(7):0,ignore<0?Set.of():picked);
    }
    void drag(int px,int py){
        if(!armed||session.part()==null)return;
        if(!moved&&Math.abs(px-press)<4&&Math.abs(py-(top+(session.part().lane()-bank)*ROW+18))<20)return;
        moved=true;
        dragLane=bank+Math.clamp((py-top)/ROW,0,3);
        ghost=position(px-dragX,session.selected);
        ui.dirty=true;
    }
    void release(){
        if(!armed)return;
        armed=false;
        if(!moved||session.part()==null)return;
        moved=false;
        if(selection!=session.cut())return;
        try{
            var next=selection.move(picked,ghost-session.part().start(),dragLane-session.part().lane());
            session.time=ghost;
            session.apply(next);
            selection=next;
        }catch(IllegalArgumentException e){session.status=e.getMessage();}
    }
    private void track(int index){
        Track t=session.cut().tracks().get(index);
        var options=new ArrayList<>(List.of(t.locked()?"Unlock":"Lock",t.mute()?"Unmute":"Mute",t.solo()?"End solo":"Solo"));
        if(video(index))options.add(t.hidden()?"Show":"Hide");
        options.add("Link controls to track");
        if(t.group()!=0)options.add("Unlink controls");
        ui.choose("Track "+laneName(index),options,"",choice->{
            if(choice.equals("Link controls to track")){
                var lanes=session.cut().lanes(true);
                ui.choose("Link lock, mute, solo and visibility",lanes.stream().filter(l->!l.equals(laneName(index))).toList(),"",
                        to->session.apply(session.cut().trackGroup(index,lanes.indexOf(to))));
                return;
            }
            if(choice.equals("Unlink controls")){session.apply(session.cut().trackGroup(index,-1));return;}
            int n=options.indexOf(choice);
            session.apply(session.cut().track(index,new Track(t.locked()^(n==0),t.hidden()^(n==3),t.mute()^(n==1),t.solo()^(n==2))));
        });
    }
    boolean selectAt(int px,int py){
        if(px<LEFT||px>=LEFT+width()||py<top||py>=top+ROW*4)return false;
        long time=origin+ticks(px-LEFT);
        int lane=bank+(py-top)/ROW;
        for(int i=0;i<session.cut().parts().size();i++){
            var part=session.cut().parts().get(i);
            if(part.lane()==lane&&time>=part.start()&&time<part.end()){
                pick(i,false);
                session.seek(Math.clamp(session.cut().nearest(time),part.start(),part.end()-1));
                return true;
            }
        }
        return false;
    }
    private List<Storage.Entry> known;
    private final Map<String,Storage.Entry> files=new HashMap<>();
    private final Set<Source> visible=new HashSet<>();
    private long revision;
    boolean waiting;
    boolean changed(){return revision!=session.waves.revision;}
    private void prepareMedia(){
        revision=session.waves.revision;
        visible.clear();
        waiting=false;
        var entries=ui.engine.library.editorMedia();
        if(entries==known)return;
        known=entries;
        files.clear();
        for(var entry:entries)files.put(entry.path().toString(),entry);
    }
    /** One source thumbnail and peaks for the visible source range. No decoding on the GUI thread. */
    private void strip(Part part,int left,int right,int line){
        var source=part.source();
        int label=left+8,mid=line+15;
        if(source.title()!=null){
            ui.text("T   "+source.title().text().replace((char)10,' '),label,mid,12,INK,true,right-label-10);
            return;
        }
        var file=files.get(source.path());
        boolean available=file!=null&&file.modified()==source.modified()&&file.bytes()==source.bytes()
                &&(visible.contains(source)||visible.size()<12);
        if(available){
            visible.add(source);
            if(video(part.lane())&&right-left>115){
                var detail=ui.engine.library.detail(file);
                if(detail==null)waiting=true;
                else if(detail.image()!=null){
                    var image=detail.image();
                    double ratio=Math.min(40./image.getWidth(),22./image.getHeight());
                    int w=(int)Math.round(image.getWidth()*ratio),h=(int)Math.round(image.getHeight()*ratio);
                    ui.g.drawImage(image,label+(40-w)/2,line+(30-h)/2,w,h,null);
                    label+=47;
                }
            }
            if(!part.held()&&source.audio()&&right-label>28){
                var wave=session.waves.request(session.tools,known,source,ui.engine.settings().editorBackground);
                if(wave!=null&&wave.failure()==null){
                    mid-=4;
                    ui.g.setColor(new java.awt.Color(0x81d7b6));
                    for(int i=label;i<right-4;i+=2){
                        long a=Math.max(part.start(),origin+ticks(i-LEFT));
                        long b=Math.min(part.end(),origin+ticks(i-LEFT+2));
                        long first=part.footageAt(a),last=part.footageAt(b);
                        int peak=wave.peak(Math.min(first,last),Math.max(first,last));
                        int h=(int)Math.round(Math.sqrt(peak/255.)*5);
                        if(h>0)ui.g.fillRect(i,line+22-h,1,h*2);
                    }
                }else if(wave!=null){
                    ui.text("!",right-15,line+15,12,RED,true,12);
                    ui.hit(right-18,line,18,29,wave.failure(),()->ui.details("Waveform",wave.failure()));
                }
            }
        }
        String path=source.path();
        String name=path.substring(Math.max(path.lastIndexOf('/'),path.lastIndexOf((char)92))+1);
        ui.text((part.group()==0?"":"G"+part.group()+"   ")+(part.reversed()?"REV   ":"")+name,label,mid,12,INK,true,right-label-10);
    }
    int playhead(){
        return session.time>=origin&&session.time<origin+span?x(session.time):-1;
    }
    void draw(int y,boolean externalHead){
        prepareMedia();
        sync();
        var c=session.cut();
        bank=Math.min(bank,c.tracks().size()-4);
        if(session.part()!=null)bank=session.part().lane()/4*4;
        top=y+36;
        ui.round(0,y,ui.W,ui.H-y,0,NAV);
        ui.button("Tracks "+(bank/4+1)+"/"+c.tracks().size()/4,18,ui.H-34,102,28,false,()->{
            var pages=new ArrayList<String>();
            for(int i=0;i<c.tracks().size();i+=4)pages.add(String.join("   ",c.lanes(true).subList(i,i+4)));
            int size=pages.size();
            if(size<8)pages.add("Add 2 video + 2 audio");
            ui.choose("Visible tracks",pages,pages.get(bank/4),choice->{
                int index=pages.indexOf(choice);
                if(index==size)session.apply(c.moreTracks());
                if(session.beforeGrade){
                    session.beforeGrade=false;
                    session.preview(false);
                }
                bank=index*4;
                session.selected=-1;
                for(int i=0;i<c.parts().size();i++){
                    if(c.parts().get(i).lane()/4==index){session.selected=i;break;}
                }
            });
        });

        ui.button(snap?"Snap on":"Snap off",18,y+3,102,29,snap,()->snap=!snap);
        ui.hit(LEFT,y,width(),ROW*5,"Seek",()->session.seek(position(ui.clickX,-1)));
        long step=SECOND;
        while(x(origin+step)-LEFT<80)step*=2;
        for(long t=(origin+step-1)/step*step;t<=origin+span;t+=step){
            int left=x(t);
            ui.text((t/SECOND)+"s",left+4,y+18,12,SUB,false,ui.W-20-left);
            ui.round(left,y+29,1,6,0,MUTED);
        }
        for(int i=0;i<4;i++){
            int lane=bank+i,line=top+ROW*i;
            var t=c.tracks().get(lane);
            String label=laneName(lane)+(t.group()!=0?" ·"+t.group():"")+(t.locked()?"  L":"")+(t.mute()?"  M":"")+(t.hidden()?"  H":"")+(t.solo()?"  S":"");
            ui.button(label,18,line+2,102,30,false,()->track(lane));
            ui.round(LEFT,line+2,width(),30,5,CARD);
        }
        for(int i=0;i<c.parts().size();i++){
            int index=i;
            var p=c.parts().get(i);
            if(p.lane()<bank||p.lane()>=bank+4)continue;
            int left=Math.max(LEFT,x(p.start())),right=Math.min(LEFT+width(),x(p.end())),line=top+(p.lane()-bank)*ROW+2;
            if(right<=left)continue;
            boolean active=picked.contains(i);
            int shade=video(p.lane())?(active?0x354d33:0x2a3a50):(active?0x146653:0x19493f);
            boolean hover=ui.hit(left,line,right-left,30,switch(tool){
                case "Blade"->"Split at cursor";
                case "Multi"->"Toggle selection";
                default->"Select or drag to place";
            },()->press(index,p));
            ui.round(left,line,Math.max(1,right-left-1),30,5,hover?0x46604d:shade);
            if(active){
                ui.round(left,line,3,30,1,LILAC);
                ui.round(left,line,Math.max(1,right-left-1),2,1,LILAC);
            }
            if(right-left>30)strip(p,left,right,line);
            for(var key:p.keys()){
                int point=x(p.timeline(key));
                if(point>=left&&point<right)ui.dot(point,line+26,5,LILAC);
            }
        }
        if(moved&&session.part()!=null){
            for(int index:picked){
                Part p=c.parts().get(index);
                long start=ghost+p.start()-session.part().start();
                int lane=dragLane+p.lane()-session.part().lane();
                if(lane<bank||lane>=bank+4)continue;
                int left=Math.max(LEFT,x(start)),right=Math.min(LEFT+width(),x(start+p.length()));
                if(right>left)ui.round(left,top+(lane-bank)*ROW+14,right-left,5,2,MINT);
            }
        }
        for(long marker:c.markers())if(marker>=origin&&marker<=origin+span)ui.dot(x(marker),y+28,7,MINT);
        if(!externalHead&&session.time>=origin&&session.time<=origin+span){
            int head=x(session.time);
            ui.round(head-1,y+25,2,ROW*4+8,1,INK);
            ui.round(head-5,y+22,10,8,3,INK);
        }
    }
}
