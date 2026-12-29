package dev.vclip.gui;

import dev.vclip.edit.VideoSession;
import static dev.vclip.gui.Canvas.*;
import static dev.vclip.edit.Cut.*;

/** Four channels at a time, with a fixed post-limiter master and sample peaks. */
final class Mixer {
    private int bank;
    private long drawn;
    boolean due(){return System.nanoTime()-drawn>=100_000_000L;}
    void draw(Studio ui,VideoSession session,int x,int y,int w,int h){
        drawn=System.nanoTime();
        var c=session.cut();
        int count=Math.min(4,Math.max(1,w/108-1));
        int max=Math.max(0,c.tracks().size()-count);
        bank=Math.min(max,bank);
        ui.panel(x,y,w,h);
        ui.text("MIXER   /   "+(bank+1)+" – "+(bank+count)+" of "+c.tracks().size(),x+14,y+19,13,ui.accent,true,w-120);
        ui.button("‹",x+w-87,y+6,35,25,false,bank>0?()->bank=Math.max(0,bank-count):null);
        ui.button("›",x+w-46,y+6,35,25,false,bank<max?()->bank=Math.min(max,bank+count):null);
        int cell=(w-12)/(count+1);
        for(int i=0;i<=count;i++){
            int lane=bank+i;
            boolean master=i==count;
            var track=master?null:c.tracks().get(lane);
            int db=master?c.masterDb():track.db();
            boolean locked=!master&&track.locked();
            int left=x+9+cell*i,width=cell-6,top=y+38;
            ui.round(left,top,width,h-46,7,master?NAV:FIELD);
            ui.center(master?"MASTER":laneName(lane)+(locked?"  ·  Locked":""),left,top+14,width,12,master?ui.accent:INK,true);
            int fx=left+10,fw=width-20,fy=top+47;
            if(!master){
                // Keep the meter beside the fader so small windows retain all strip controls.
                float peak=session.player.strip(lane,false);
                boolean clipped=session.player.strip(lane,true)>=1;
                int length=75,base=top+99;
                int lit=(int)(length*Math.clamp(1+Math.log10(Math.max(peak,0.001))/3,0,1));
                ui.round(left+2,base-length,3,length,1,LINE);
                if(lit>0)ui.round(left+2,base-lit,3,lit,1,clipped?RED:MINT);
                if(clipped)ui.round(left+2,base-length-5,3,4,1,RED);
            }
            java.util.function.IntConsumer gain=n->session.apply(master?c.master(n):c.strip(lane,n,track.pan(),track.bypass()));
            boolean hot=ui.hit(fx,fy-8,fw,19,"Set fader level",locked?null:()->
                    gain.accept(Math.clamp(Math.round((ui.clickX-fx)*72f/fw)-60,-60,12)));
            ui.round(fx,fy,fw,3,1,LINE);
            int pos=(db+60)*fw/72;
            if(pos>0)ui.round(fx,fy,pos,3,1,locked?MUTED:ui.accent);
            ui.round(fx+pos-3,fy-5,7,13,3,hot?ui.accent:INK);
            ui.center(db==-60?"Silent":db+" dB",left,top+32,width,12,SUB,false);
            ui.hit(left+3,top+21,width-6,18,"Enter exact level",locked?null:()->ui.edit("Channel level",
                    "−60 dB silences the channel  /  +12 dB maximum",""+db,t->gain.accept(Integer.parseInt(t))));
            int at=top+65;
            if(master){
                for(int channel=0;channel<2;channel++){
                    int v=session.player.peak(channel==1);
                    int fill=(int)(fw*Math.clamp(1+Math.log10(Math.max(1,v)/32768.)/3,0,1));
                    ui.round(fx,at+channel*12,fw,7,3,LINE);
                    if(fill>0)ui.round(fx,at+channel*12,fill,7,3,v>=32000?RED:MINT);
                }
                boolean limit=session.player.nearLimit();
                ui.center(limit?"Near limit":"L   /   R",left,at+38,width,12,limit?RED:SUB,true);
            }else{
                int inner=width-12;
                ui.button("Pan  "+track.pan(),left+6,at,inner,22,false,locked?null:()->ui.edit("Stereo balance",
                        "−100 left  /  0 center  /  +100 right",""+track.pan(),
                        t->session.apply(c.strip(lane,db,Integer.parseInt(t),track.bypass()))));
                int unit=inner/3;
                ui.button("M",left+6,at+26,unit-2,23,track.mute(),()->session.apply(c.track(lane,
                        new Track(locked,track.hidden(),!track.mute(),track.solo()))));
                ui.button("S",left+6+unit,at+26,unit-2,23,track.solo(),()->session.apply(c.track(lane,
                        new Track(locked,track.hidden(),track.mute(),!track.solo()))));
                ui.button("FX",left+6+unit*2,at+26,unit,23,!track.bypass(),locked?null:()->
                        session.apply(c.strip(lane,db,track.pan(),!track.bypass())));
            }
        }
    }
}
