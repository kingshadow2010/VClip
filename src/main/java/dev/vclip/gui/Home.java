package dev.vclip.gui;

import dev.vclip.storage.*;
import java.awt.*;
import java.awt.geom.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.ArrayList;
import java.util.Locale;
import static dev.vclip.gui.StudioShell.*;

final class Home {
    private final Studio ui;
    private static final DateTimeFormatter DATE=DateTimeFormatter.ofPattern("MMM d  HH:mm",Locale.ENGLISH);
    private static final List<String> FILTERS=List.of("All media","Videos","Images","Exports","Favorites");
    private String filter="All media";
    Home(Studio ui){this.ui=ui;}

    void draw(Library.Index index,String binding){
        var lib=ui.engine.library;
        var prefs=lib.workspace;
        boolean compact=prefs.compact()||ui.H<660;
        int x=ui.x,side=prefs.widgets().isEmpty()?0:Math.clamp(ui.w/4,256,340);
        int w=ui.w-(side==0?0:side+18);
        int cols=Math.clamp((w+14)/258,2,5);
        int hero=compact?194:216,stat=compact?62:78;
        int card=Math.min(compact?193:ui.H<800?212:252,((w+14)/cols-14)*9/16+79);
        int bottom=ui.H-(ui.edited||ui.engine.applying()?67:0);
        int total=hero+stat+card+(ui.H<800?155:193);
        int stack=0;
        for(var widget:prefs.widgets())stack+=height(widget)+14;
        ui.maxScroll=Math.max(0,74+Math.max(total,stack)-bottom);
        ui.scroll=Math.min(ui.scroll,ui.maxScroll);
        int top=74-ui.scroll;
        ui.clip(x-2,55,ui.w+5,bottom);
        hero(x,top,w,hero,binding);
        int y=top+hero+14;
        int cell=(w+12)/4;
        stat(x,y,cell-12,stat,"film","Clips",""+index.entries().size(),()->ui.collection("Videos"));
        stat(x+cell,y,cell-12,stat,"photo","Screenshots",""+lib.shelves.images().size(),()->ui.collection("Images"));
        stat(x+cell*2,y,cell-12,stat,"save","Exports",""+lib.shelves.exports().size(),()->ui.collection("Exports"));
        stat(x+cell*3,y,w-cell*3,stat,"Storage","Free space",bytes(index.free()),()->ui.navigate(5));
        y+=stat+35;
        ui.text("Recent media",x,y,21,INK,true,w-310);
        ui.button(filter,x+w-261,y-16,114,32,false,()->ui.choose("Recent media",FILTERS,filter,s->filter=s));
        action(x+w-137,y-19,137,"Media library","View library",()->ui.collection(filter));
        var files=switch(filter){
            case "Images"->lib.shelves.images();
            case "Exports"->lib.shelves.exports();
            case "Videos"->index.entries();
            case "Favorites"->lib.favorites;
            default->lib.media;
        };
        y+=30;
        if(files.isEmpty()){
            ui.panel(x,y,w,card);
            ui.icon("Media library",x+w/2-17,y+card/2-56,34,ui.accent);
            ui.center(filter.equals("All media")?"Your first capture starts here":"No matching media",x,y+card/2,w,19,INK,true);
            ui.center(filter.equals("Favorites")?"Use the star on a media card to save it here":"Save a replay with "+binding+" or take a screenshot in a world",x,y+card/2+30,w,14,SUB,false);
        }else if(!ui.priming)ui.grid(files,0,cols,1,y,card,w);
        y+=card;
        if(ui.H<800)y+=12;
        else{
            ui.text("Quick actions",x,y+32,19,INK,true,w);
            y+=54;
        }
        action(x,y,cell-12,"edit","Video editor",()->ui.editor(false));
        action(x+cell,y,cell-12,"photo","Photo editor",()->ui.editor(true));
        action(x+cell*2,y,cell-12,"folder","Projects",ui::projects);
        action(x+cell*3,y,w-cell*3,"Recording","Recording",()->ui.navigate(2));
        int right=x+w+18;
        for(var name:prefs.widgets()){
            widget(name,right,top,side);
            top+=height(name)+14;
        }
        ui.clip(0,0,ui.W,ui.H);
        if(ui.maxScroll>0){
            int range=bottom-56,bar=range*range/(range+ui.maxScroll);
            ui.round(ui.W-10,56+(range-bar)*ui.scroll/ui.maxScroll,4,bar,2,0x454b51);
        }
    }

    private void customize(){
        var lib=ui.engine.library;
        var p=lib.workspace;
        var items=new ArrayList<>(List.of(p.compact()?"Expanded layout":"Compact layout","Accent  ·  "+p.accent()));
        for(var s:Workspace.ALL)items.add((p.widgets().contains(s)?"Hide ":"Show ")+s);
        if(p.widgets().size()>1)items.add("Move widget to top");
        ui.choose("Customize dashboard",items,"",s->{
            if(s.endsWith("layout"))lib.customize("Density");
            else if(s.startsWith("Accent"))ui.choose("Accent color",List.of("Lime","Mint","Sky","Apricot"),p.accent(),lib::customize);
            else if(s.startsWith("Move"))ui.choose("Move to top",p.widgets(),"",name->lib.customize("First "+name));
            else lib.customize(s.substring(5));
        });
    }

    private void hero(int x,int y,int w,int h,String binding){
        var engine=ui.engine;
        var live=engine.live();
        var p=live==null?engine.settings():live.video().cfg;
        ui.sky.paint(ui,x,y,w,h);
        int left=x+24,tail=y+h-60;
        String status=engine.status();
        boolean on=status.equals("Active"),paused=status.equals("Paused");
        int tone=on?ui.accent:p.recordingEnabled?0xffce80:SUB;
        String source=p.desktopCapture?"Desktop":engine.windowMode()?"Game window":"Minecraft";
        if(p.recordingEnabled)ui.pulse(left+7,y+26,tone);else ui.dot(left+7,y+26,8,tone);
        boolean hot=ui.hit(left,y+10,w/2,32,paused?"Replay paused · check focus and recording settings":"Recording settings · "+status,()->ui.navigate(2));
        ui.text("REPLAY "+status.toUpperCase(Locale.ROOT)+"    /    "+source.toUpperCase(Locale.ROOT),
                left+23,y+26,12,hot?INK:tone,true,w/2-24);
        int size=h<200?34:41;
        int mid=y+h/3-2;
        ui.text("VClip",left,mid,size,INK,true,w);
        ui.text("Studio",left+ui.length("VClip",size,true)+10,mid,size,ui.accent,true,w/2);
        String encoder=live==null?"Encoder idle":codec(live.video().codec);
        ui.text(p.width()+" × "+p.height()+"    ·    "+p.fps+" FPS target    ·    "+encoder,left,y+h/2,14,INK,false,w-152);
        double seconds=live==null?0:live.video().ring.displaySeconds();
        int bar=Math.min(w-182,314);
        ui.meter(left,tail-21,bar,5,seconds/p.clipDurationSeconds,ui.accent);
        String time=(int)seconds+"s  /  "+p.clipDurationSeconds+"s";
        ui.text(time,left+bar+13,tail-19,13,INK,true,110);
        boolean busy=engine.saving();
        ui.button(busy?"Cancel save":"Save clip   "+binding,left,tail,133,38,true,busy?engine::cancel:engine::save);
        action(left+142,tail,135,"camera","Screenshot",ui.snapshot);
        ui.button(p.recordingEnabled?"Stop replay":"Start replay",left+286,tail,112,38,false,()->{
            if(ui.edited||engine.applying()){engine.notice("Finish applying settings first");return;}
            ui.draft=engine.settings().copy();
            ui.draft.recordingEnabled=!ui.draft.recordingEnabled;
            ui.apply();
        });
        var take=engine.take();
        String label=take==null?"Record":take.stopping()?"Saving…":"Stop · "+take.seconds()+"s";
        int buttonWidth=Math.min(125,w-454);
        if(buttonWidth>=87)ui.button(label,left+407,tail,buttonWidth,38,take!=null,engine::toggleTake);
        else ui.button(label,x+w-162,y+11,106,34,take!=null,engine::toggleTake);
        ui.round(x+w-47,y+11,34,34,10,NAV);
        ui.iconButton("Settings","Customize dashboard",x+w-46,y+12,this::customize);
    }
    private void action(int x,int y,int w,String icon,String name,Runnable run){
        boolean hot=ui.hit(x,y,w,38,name,run);
        ui.round(x,y,w,38,9,hot?ui.tint(FIELD,0x42494d):FIELD);
        ui.icon(icon,x+12,y+10,18,hot?ui.accent:SUB);
        ui.text(name,x+38,y+19,14,INK,true,w-42);
    }
    private void stat(int x,int y,int w,int h,String icon,String label,String value,Runnable action){
        boolean hot=ui.hit(x,y,w,h,"",action);
        ui.round(x,y,w,h,12,hot?ui.tint(CARD,FIELD):CARD);
        int left=x+15;
        if(w>=175){
            ui.round(left,y+h/2-19,38,38,11,blend(CARD,ui.accent,hot?.2:.09));
            ui.icon(icon,left+9,y+h/2-10,20,ui.accent);
            left+=50;
        }
        ui.text(label,left,y+h/2-13,13,SUB,false,x+w-left-7);
        ui.text(value,left,y+h/2+10,20,INK,true,x+w-left-7);
    }
    private int height(String widget){
        return switch(widget){case "Storage"->206;case "Activity"->238;default->250;};
    }
    private void widget(String name,int x,int y,int w){
        if(y>ui.H||y+height(name)<55)return;
        var engine=ui.engine;
        var lib=engine.library;
        var live=engine.live();
        var cfg=live==null?engine.settings():live.video().cfg;
        ui.panel(x,y,w,height(name));
        int page=switch(name){case "Storage"->5;case "Activity"->1;default->4;};
        String glyph=switch(name){case "Storage"->"Storage";case "Activity"->"time";default->"Performance";};
        ui.icon(glyph,x+16,y+17,19,ui.accent);
        ui.text(name.equals("Activity")?"Recent activity":name,x+44,y+26,16,INK,true,w-85);
        ui.iconButton("next","Open "+name,x+w-44,y+10,()->ui.navigate(page));
        ui.rule(x+18,y+50,w-36,LINE);
        int a=x+18,b=w-36;
        switch(name){
            case "Storage"->{
                var u=lib.usage;
                ui.text(bytes(u.total())+"  used",a,y+75,17,INK,true,b);
                int n=(int)(b*(double)u.video()/Math.max(1,u.total()));
                int i=(int)(b*(double)u.images()/Math.max(1,u.total()));
                ui.round(a,y+96,b,7,3,u.total()==0?FIELD:0xf5bf75);
                ui.round(a,y+96,n,7,3,ui.accent);
                ui.round(a+n,y+96,i,7,2,0x7abfff);
                line(a,b,y+126,"Videos",bytes(u.video()),ui.accent,1);
                line(a,b,y+155,"Images",bytes(u.images()),0x7abfff,1);
                line(a,b,y+184,"Projects",bytes(u.projects()),0xf5bf75,1);
            }
            case "Activity"->{
                int cy=y+71;
                if(lib.usage.activity().isEmpty())ui.text("No recent files",a,cy,14,SUB,false,b);
                for(var event:lib.usage.activity()){
                    if(cy>y+207)break;
                    ui.dot(a+3,cy,6,ui.accent);
                    ui.text(event.label(),a+14,cy,13,INK,true,b-103);
                    ui.text(DATE.format(Instant.ofEpochMilli(event.at()).atZone(ZoneId.systemDefault())),a+b-86,cy,12,MUTED,false,86);
                    ui.text(event.file(),a+14,cy+18,12,MUTED,false,b-14);
                    cy+=43;
                }
            }
            default->{
                var video=live==null?null:live.video();
                String audio=engine.audioError().isBlank()?label(cfg.audioMode):"Check device";
                if(live!=null&&live.audio().active()>0)audio+=" · "+live.audio().active()+" active";
                long elapsed=video==null?0:video.ring.endSlot()/Math.max(1,cfg.fps);
                line(a,b,y+73,"Replay timeline",video==null?"—":String.format(Locale.ROOT,"%02d:%02d:%02d",elapsed/3600,elapsed/60%60,elapsed%60),0,2);
                line(a,b,y+103,"Recent / target FPS",(video==null?"—":video.ring.recentFps())+" / "+cfg.fps,0,4);
                line(a,b,y+133,"Encoder",video==null?"Idle":codec(video.codec),0,2);
                line(a,b,y+163,"Audio",audio,0,3);
                line(a,b,y+193,"Dropped / held",video==null?"—":video.frames.dropped.sum()+" / "+video.held(),0,4);
                line(a,b,y+219,"Memory",bytes(ui.memory())+" / "+cfg.memoryMiB+" MiB",0,4);
                ui.meter(a,y+236,b,4,ui.memory()/(cfg.memoryMiB*1048576.),ui.accent);
            }
        }
    }
    private void line(int x,int w,int y,String name,String value,int color,int page){
        boolean hot=ui.hit(x,y-14,w,28,name+" · "+value,()->ui.navigate(page));
        if(color!=0)ui.dot(x+4,y,8,color);
        ui.text(name,x+(color==0?0:16),y,13,SUB,false,w);
        int space=w-ui.length(name,13,false)-12-(color==0?0:16);
        int area=Math.min(space,ui.length(value,13,true));
        ui.text(value,x+w-area,y,13,hot?ui.accent:INK,true,area);
    }
}
