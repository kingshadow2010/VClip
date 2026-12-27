package dev.vclip.gui;

import dev.vclip.edit.*;
import dev.vclip.edit.Grade.Bank;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.util.*;
import static dev.vclip.edit.Cut.*;
import static dev.vclip.gui.Canvas.*;

/** Keep pointer motion local. Commit a single history entry and decode on release. */
final class ColorPanel {
    private final Studio ui;
    private final VideoSession session;
    private final VideoScopes scopes=new VideoScopes();
    private Bank bank=Bank.Primary;
    private int origin,width,cx,cy,radius;
    private Param slider;
    private Part original,draft;
    private static final BufferedImage DISC=wheel();
    private static BufferedImage wheel(){
        var image=new BufferedImage(256,256,BufferedImage.TYPE_INT_ARGB);
        for(int y=0;y<256;y++)for(int x=0;x<256;x++){
            double r=Math.hypot(x-127.5,y-127.5)/127.5;
            if(r>1)continue;
            float angle=(float)(Math.atan2(y-127.5,x-127.5)/Math.TAU);
            image.setRGB(x,y,Color.HSBtoRGB(angle,(float)r,.84f));
        }
        return image;
    }
    ColorPanel(Studio ui,VideoSession session){this.ui=ui;this.session=session;}
    void scope(BufferedImage frame,int width,int bottom){scopes.draw(ui,frame,width,bottom);}
    void finishCompare(){
        if(session.beforeGrade){session.beforeGrade=false;session.preview(false);}
    }
    private void start(Param key){
        session.player.stop();
        slider=key;
        draft=original=session.part();
        drag(ui.clickX,ui.clickY);
    }
    boolean drag(int x,int y){
        if(draft==null)return false;
        if(slider!=null){
            double position=Math.clamp((x-origin)/(double)width,0,1);
            draft=original.adjust(slider,slider.min+(int)Math.round(position*(slider.max-slider.min)));
        }else{
            int hue=(int)Math.round(360*Math.atan2(y-cy,x-cx)/Math.TAU);
            int strength=(int)Math.min(100,Math.round(100*Math.hypot(x-cx,y-cy)/radius));
            draft=original.adjust(bank.controls.getFirst(),Math.floorMod(hue,360)).adjust(bank.controls.getLast(),strength);
        }
        ui.dirty=true;
        return true;
    }
    void release(){
        if(draft==null)return;
        Part target=draft;
        draft=null;
        if(original==session.part()&&!original.equals(target))commit(target);
        ui.dirty=true;
    }
    private void commit(Part part){
        try{session.apply(session.cut().replace(session.selected,part));}
        catch(IllegalArgumentException e){session.status=e.getMessage();}
    }
    private static String name(Param key){
        var n=key.name().toLowerCase(Locale.ROOT).replace('_',' ');
        return Character.toUpperCase(n.charAt(0))+n.substring(1);
    }
    private void control(Part p,Param k,int x,int y,int w,int h){
        int value=p.value(k);
        int inset=Math.min(103,w*43/100);
        origin=x+inset;width=w-inset-43;
        boolean hot=ui.hit(origin-5,y,width+10,h,"Drag to adjust "+name(k),()->start(k));
        int at=origin+(value-k.min)*width/(k.max-k.min);
        int base=origin+(k.initial-k.min)*width/(k.max-k.min);
        int cy=y+h/2;
        ui.text(name(k),x,cy,12,hot?INK:SUB,true,inset-6);
        ui.round(origin,cy-2,width,4,2,LINE);
        ui.round(Math.min(at,base),cy-2,Math.abs(at-base),4,2,LILAC);
        ui.dot(at,cy,hot?11:8,k==slider&&draft!=null?INK:LILAC);
        boolean edit=ui.hit(x+w-36,y,36,h,"Enter exact value",()->
            ui.edit(name(k),k.min+" to "+k.max+"  ·  default "+k.initial+
                (k==Param.EXPOSURE?"  ·  hundredths of a stop":""),""+value,
                text->session.apply(session.cut().replace(session.selected,p.adjust(k,Integer.parseInt(text))))));
        ui.round(x+w-36,cy-10,36,21,5,edit?LINE:FIELD);
        ui.center(""+value,x+w-36,cy,36,12,INK,true);
    }
    private void drawDisc(Part p,int x,int y,int w,int h){
        radius=Math.min(h/2-4,w/2-5);
        cx=x+w/2;cy=y+h/2;
        ui.g.drawImage(DISC,cx-radius,cy-radius,radius*2,radius*2,null);
        int degrees=p.value(bank.controls.getFirst()),amount=p.value(bank.controls.getLast());
        double angle=Math.toRadians(degrees),r=radius*amount*.01;
        int a=cx+(int)Math.round(Math.cos(angle)*r),b=cy+(int)Math.round(Math.sin(angle)*r);
        ui.dot(a,b,13,BG);ui.dot(a,b,9,INK);ui.dot(a,b,5,BG);
        ui.hit(cx-radius,cy-radius,radius*2,radius*2,"Drag to tint · center for neutral",()->start(null));
        if(w>2*radius+94){
            ui.text(degrees+"°",x,cy-10,12,INK,true,45);
            ui.text(amount+"%",x,cy+10,12,SUB,true,45);
        }
    }
    private void ifCurrent(Part p,Runnable action){
        if(session.part()==p)action.run();
        else session.status="Selection changed · LUT not applied";
    }
    private void importLook(Part p){
        session.inspect(Luts::imports,items->ifCurrent(p,()->{
            if(items.isEmpty()){ui.message("No .cube files","Open inbox and copy a 3D .cube file there, then choose Import.");return;}
            var names=items.stream().map(f->f.getFileName().toString()).toList();
            ui.choose("Import from inbox",names,"",choice->
                session.inspect(()->Luts.install(items.get(names.indexOf(choice))),
                    look->ifCurrent(p,()->commit(p.withLook(look)))));
        }));
    }
    private void selectLook(Part p){
        session.inspect(Luts::library,items->ifCurrent(p,()->{
            if(items.isEmpty()){ui.message("No imported LUTs","Copy a .cube file to the inbox and choose Import.");return;}
            var names=items.stream().map(Luts.Look::label).toList();
            ui.choose("Apply a local 3D LUT",names,p.look()==null?"":p.look().label(),choice->{
                var selected=items.get(names.indexOf(choice));
                session.inspect(()->{Luts.verify(selected);return selected;},look->ifCurrent(p,()->commit(p.withLook(look))));
            });
        }));
    }
    private void looks(Part p,int x,int y,int w,int space){
        ui.text(p.look()==null?"No LUT applied":p.look().label(),x,y+13,13,INK,true,w);
        int half=(w-6)/2;
        ui.button("Open inbox",x,y+30,half,29,false,()->session.inspect(Luts::inbox,folder->ui.openFile.accept(folder.toAbsolutePath())));
        ui.button("Import",x+half+6,y+30,half,29,false,()->importLook(p));
        ui.button("Library",x,y+65,half,29,false,()->selectLook(p));
        ui.button("Remove",x+half+6,y+65,half,29,false,p.look()==null?null:()->commit(p.withLook(null)));
        if(space>=125)ui.text("3D .cube   /   size 2–33   /   2 MiB max",x,y+112,12,MUTED,false,w);
        if(space>=152)ui.text("Applied before the color controls",x,y+135,12,MUTED,false,w);
    }
    void draw(int left,int w,int bottom){
        var p=draft!=null?draft:session.part();
        if(p==null||!video(p.lane())){
            ui.center("Select a video layer",left,145,w,14,SUB,true);
            return;
        }
        ui.button(bank.label,left,108,w,27,false,()->{
            var options=Arrays.stream(Bank.values()).map(b->b.label).toList();
            ui.choose("Color controls",options,bank.label,choice->bank=Bank.values()[options.indexOf(choice)]);
        });
        ui.icon("down",left+w-26,114,15,SUB);
        int top=138,space=bottom-top-39;
        if(bank==Bank.Looks)looks(p,left,top,w,space);
        else if(bank.controls.size()==2){
            int height=space>=180?space-56:space;
            drawDisc(p,left,top,w,height);
            if(space>=180)for(int i=0;i<2;i++)control(p,bank.controls.get(i),left,top+height+i*28,w,28);
        }else{
            int step=Math.min(43,space/bank.controls.size());
            for(int i=0;i<bank.controls.size();i++)control(p,bank.controls.get(i),left,top+step*i,w,step);
            int y=top+step*bank.controls.size();
            if(y+25<top+space)ui.text(switch(bank){
                case Light->"Pivot shifts the center of contrast";
                case Red,Green,Blue->"Output % at 25 / 50 / 75% input";
                case Warm,Cool->"Hue shift in degrees";
                case Primary->"Lift shadows  /  Gain highlights";
                default->"Click a value for exact input";
            },left,y+15,12,MUTED,false,w);
        }
        ui.button(session.beforeGrade?"Show grade":"Bypass",left,bottom-35,w/2-3,27,session.beforeGrade,()->{
            session.beforeGrade=!session.beforeGrade;
            session.preview(false);
        });
        ui.button("Reset grade",left+w/2+3,bottom-35,w/2-3,27,false,()->commit(Grade.reset(p)));
    }
}
