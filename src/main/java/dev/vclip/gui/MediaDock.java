package dev.vclip.gui;

import dev.vclip.storage.*;
import java.util.function.Consumer;
import static dev.vclip.gui.Canvas.*;

/** A page is small enough to share the library thumbnail LRU, even with recent items visible. */
final class MediaDock {
    private final Studio ui;
    private int page;
    boolean waiting;
    MediaDock(Studio ui){this.ui=ui;}

    void draw(int width,int bottom,Consumer<Storage.Entry> place){
        int x=16,top=100;
        int count=Math.max(1,(bottom-top-44)/61);
        var lib=ui.engine.library;
        var files=lib.media;
        waiting=false;
        page=Math.clamp(page,0,Math.max(0,(files.size()-1)/count));
        ui.panel(x,top,width,bottom-top);
        ui.icon("folder",x+12,top+13,17,LILAC);
        ui.text("Media",x+37,top+21,15,INK,true,width-124);
        ui.text(""+files.size(),x+width-95,top+21,12,SUB,true,29);
        if(page>0)ui.iconButton("back","Previous sources",x+width-68,top+5,()->page--);
        if((page+1)*count<files.size())ui.iconButton("next","More sources",x+width-36,top+5,()->page++);
        for(int i=0;i<count&&page*count+i<files.size();i++){
            var entry=files.get(page*count+i);
            int y=top+43+i*61;
            var detail=lib.detail(entry);
            if(detail==null)waiting=true;
            boolean hot=ui.hit(x+6,y,width-12,57,"Insert at playhead  /  "+entry.name(),()->place.accept(entry));
            if(hot)ui.round(x+6,y,width-12,57,7,ui.tint(CARD,FIELD));
            ui.round(x+12,y+6,78,44,6,BG);
            String label="Loading";
            if(detail!=null){
                var im=detail.image();
                if(im!=null){
                    double scale=Math.min(78./im.getWidth(),44./im.getHeight());
                    int w=(int)Math.round(im.getWidth()*scale),h=(int)Math.round(im.getHeight()*scale);
                    ui.g.drawImage(im,x+12+(78-w)/2,y+6+(44-h)/2,w,h,null);
                }
                var info=detail.info();
                label=info==null?"Unavailable":Catalog.still(entry.path())?"Image  /  "+info.height()+"p":
                        "%d:%02d   /   %dp".formatted((int)info.duration()/60,(int)info.duration()%60,info.height());
            }
            ui.text(entry.name(),x+100,y+18,13,hot?LILAC:INK,true,width-110);
            ui.text(label,x+100,y+38,12,SUB,false,width-110);
        }
    }
}
