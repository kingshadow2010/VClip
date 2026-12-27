package dev.vclip.gui;

import dev.vclip.edit.*;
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
        return session.cut().snap(time,snap?ticks(7):0,ignore);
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
        int i=session.selected;
        try{
            session.apply(session.cut().replace(i,session.part().place(dragLane,ghost)));
            session.seek(ghost);
        }catch(IllegalArgumentException e){session.status=e.getMessage();}
    }
    private void track(int index){
        Track t=session.cut().tracks().get(index);
        var options=new ArrayList<>(List.of(t.locked()?"Unlock":"Lock",t.mute()?"Unmute":"Mute",t.solo()?"End solo":"Solo"));
        if(video(index))options.add(t.hidden()?"Show":"Hide");
        ui.choose("Track "+laneName(index),options,"",choice->{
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
                session.selected=i;
                session.seek(Math.clamp(session.cut().nearest(time),part.start(),part.end()-1));
                return true;
            }
        }
        return false;
    }
    void draw(int y){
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
            String label=laneName(lane)+(t.locked()?"  L":"")+(t.mute()?"  M":"")+(t.hidden()?"  H":"")+(t.solo()?"  S":"");
            ui.button(label,18,line+2,102,30,false,()->track(lane));
            ui.round(LEFT,line+2,width(),30,5,CARD);
        }
        for(int i=0;i<c.parts().size();i++){
            int index=i;
            var p=c.parts().get(i);
            if(p.lane()<bank||p.lane()>=bank+4)continue;
            int left=Math.max(LEFT,x(p.start())),right=Math.min(LEFT+width(),x(p.end())),line=top+(p.lane()-bank)*ROW+2;
            if(right<=left)continue;
            boolean active=session.selected==i;
            int shade=video(p.lane())?(active?0x354d33:0x2a3a50):(active?0x146653:0x19493f);
            boolean hover=ui.hit(left,line,right-left,30,"Select or drag to place",()->{
                session.selected=index;
                session.player.stop();
                press=ui.clickX;dragX=press-x(p.start());
                armed=true;moved=false;
            });
            ui.round(left,line,Math.max(1,right-left-1),30,5,hover?0x46604d:shade);
            if(active){
                ui.round(left,line,3,30,1,LILAC);
                ui.round(left,line,Math.max(1,right-left-1),2,1,LILAC);
            }
            for(var key:p.keys()){
                int point=x(p.timeline(key));
                if(point>=left&&point<right)ui.dot(point,line+26,5,LILAC);
            }
            String path=p.source().path();
            if(right-left>30)ui.text(path.substring(Math.max(path.lastIndexOf('/'),path.lastIndexOf('\\'))+1),
                    left+9,line+15,13,INK,true,right-left-18);
        }
        if(moved&&session.part()!=null){
            int left=Math.max(LEFT,x(ghost)),right=Math.min(LEFT+width(),x(ghost+session.part().length()));
            if(right>left)ui.round(left,top+(dragLane-bank)*ROW+14,right-left,5,2,MINT);
        }
        for(long marker:c.markers())if(marker>=origin&&marker<=origin+span)ui.dot(x(marker),y+28,7,MINT);
        if(session.time>=origin&&session.time<=origin+span){
            int head=x(session.time);
            ui.round(head-1,y+25,2,ROW*4+8,1,INK);
            ui.round(head-5,y+22,10,8,3,INK);
        }
    }
}
