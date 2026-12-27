package dev.vclip.gui;

import dev.vclip.edit.VideoSession;
import java.util.function.BiConsumer;
import static dev.vclip.edit.Cut.*;
import static dev.vclip.gui.Canvas.*;

/** A pointer drag forms one undo step. Never launch a decoder for every mouse move. */
final class InspectorSliders {
    private final Studio ui;
    private final VideoSession session;
    private final BiConsumer<Part,Param> animate;
    private Part original,draft;
    private Param slider;
    private int left,span;

    InspectorSliders(Studio ui,VideoSession session,BiConsumer<Part,Param> animate){
        this.ui=ui;this.session=session;this.animate=animate;
    }
    Part current(){return draft!=null?draft:session.part();}
    private void start(Param key,int origin,int width){
        session.player.stop();
        left=origin;span=width;slider=key;
        draft=original=session.part();
        drag(ui.clickX);
    }
    boolean drag(int x){
        if(draft==null)return false;
        double position=Math.clamp((x-left)/(double)span,0,1);
        draft=original.adjust(slider,slider.min+(int)Math.round(position*(slider.max-slider.min)));
        ui.dirty=true;
        return true;
    }
    void release(){
        if(draft==null)return;
        Part target=draft;
        draft=null;
        if(original==session.part()&&!original.equals(target)){
            try{session.apply(session.cut().replace(session.selected,target));}
            catch(IllegalArgumentException e){session.status=e.getMessage();}
        }
        ui.dirty=true;
    }
    void control(Part p,Param k,String label,int x,int y,int w,int h){
        if(p.keys().stream().anyMatch(point->point.param()==k)){
            ui.button(label+"   /   Edit curve",x,y+2,w,h-4,false,()->animate.accept(p,k));
            return;
        }
        int value=p.value(k);
        int inset=Math.min(103,w*43/100);
        int origin=x+inset,width=w-inset-43;
        boolean hot=ui.hit(origin-5,y,width+10,h,"Drag to adjust "+label,()->start(k,origin,width));
        int at=origin+(value-k.min)*width/(k.max-k.min);
        int base=origin+(k.initial-k.min)*width/(k.max-k.min);
        int cy=y+h/2;
        ui.text(label,x,cy,12,hot?INK:SUB,true,inset-6);
        ui.round(origin,cy-2,width,4,2,LINE);
        ui.round(Math.min(at,base),cy-2,Math.abs(at-base),4,2,LILAC);
        ui.dot(at,cy,hot?11:8,k==slider&&draft!=null?INK:LILAC);
        boolean edit=ui.hit(x+w-36,y,36,h,"Enter exact value",()->
            ui.edit(label,k.min+" to "+k.max+"  ·  default "+k.initial+
                (k==Param.EXPOSURE?"  ·  hundredths of a stop":""),""+value,
                text->session.apply(session.cut().replace(session.selected,p.adjust(k,Integer.parseInt(text))))));
        ui.round(x+w-36,cy-10,36,21,5,edit?LINE:FIELD);
        ui.center(""+value,x+w-36,cy,36,12,INK,true);
    }
}
