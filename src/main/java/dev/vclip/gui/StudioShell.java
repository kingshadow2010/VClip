package dev.vclip.gui;

import dev.vclip.storage.Library;
import java.awt.*;
import java.util.ArrayDeque;
import java.util.List;

/** Shared desktop navigation. Toolbar edits go through the same staged settings as Recording. */
abstract class StudioShell extends Preferences {
    static final int BLACK=BG, CHROME=0x14171b, GRAY=0xb0bac6, EDGE=0x30353b;
    private int rail;
    private Boolean expanded;
    abstract boolean screenshots();
    private static final String[] PAGES={"Home","Media library","Recording","Audio","Performance","Storage","Settings","About"};
    private static final String[] ICONS={"home","film","Recording","Audio","Performance","Storage","gear","about"};
    record Place(int page,String kind,String search,String order,int offset,boolean list){}
    abstract Place location();
    abstract void restore(Place place);
    private final ArrayDeque<Place> back=new ArrayDeque<>(),forward=new ArrayDeque<>();

    abstract void projects();
    abstract void collection(String name);
    abstract void editor(boolean photo);
    long transition;
    private int previousPage;
    abstract void searchMedia();
    abstract void escape();

    void remember(){
        if(back.size()==32)back.removeFirst();
        back.addLast(location());
        forward.clear();
    }

    void navigate(int target){
        if(target!=page)remember();
        showPage(target);
    }

    private void showPage(int target){
        previousPage=page;
        transition=System.nanoTime();
        animateUntil=transition+180000000L;
        page=target;
        scroll=maxScroll=0;
        clearFocus();
        if(page==3)engine.library.inputs();
        if(page<2)engine.library.refresh(engine.settings());
    }

    private void historyArrow(int left,String icon,String hint,ArrayDeque<Place> from,ArrayDeque<Place> to){
        boolean hot=!from.isEmpty()&&hit(left,11,32,32,hint,()->{
            to.addLast(location());
            Place target=from.removeLast();
            restore(target);
            showPage(target.page());
        });
        icon(icon,left+7,18,18,from.isEmpty()?0x565656:hot?INK:GRAY);
    }

    private void railButton(int index,int cy){
        navigation(ICONS[index],PAGES[index],cy,page==index&&(index!=1||!screenshots()),()->navigate(index));
    }

    private void navigation(String id,String name,int cy,boolean active,Runnable action){
        boolean hot=hit(6,cy-21,rail-12,42,rail==58?name:"",action);
        if(hot||active)round(8,cy-20,rail-16,40,10,active?blend(CHROME,accent,.115):tint(CHROME,EDGE));
        if(active)round(0,cy-11,3,22,2,accent);
        int color=active?accent:hot?INK:GRAY;
        icon(id,19,cy-10,20,color);
        if(rail>58)text(name,50,cy,14,color,active,rail-60);
    }

    private void profileMenu(){
        choose("Capture settings",List.of("Resolution","Frame rate","Recording settings"),"",choice->{
            switch(choice){
                case "Resolution" -> choose(choice,List.of("480p","720p","1080p","1440p","Custom"),label(draft.resolution),s->{
                    draft.resolution=s.equals("Custom")?"custom":s;
                    if(s.equals("Custom"))navigate(2);
                    edited=true;
                });
                case "Frame rate" -> choose(choice,List.of("24","30","48","60","120"),""+draft.fps,s->{
                    draft.fps=Integer.parseInt(s);
                    edited=true;
                });
                default -> navigate(2);
            }
        });
    }

    private void dropdown(int left,int width,String title,String hint,Runnable action){
        boolean hot=hit(left,10,width,34,hint,action);
        round(left,10,width,34,8,hot?tint(CARD,FIELD):CARD);
        text(title,left+8,27,14,hot?INK:0xc3c3c5,false,width-33);
        icon("down",left+width-21,20,15,GRAY);
    }

    void desktop(Library.Index index,String binding){
        boolean wide=W>=1140&&(expanded==null?W>=1340:expanded);
        rail=wide?174:58;
        x=rail+24;w=W-x-24;
        round(0,0,W,H,0,CHROME);
        round(rail,54,W-rail,H-54,0,BG);
        rule(rail,53,W-rail,LINE);
        round(rail-1,54,1,H-54,0,LINE);
        logo(13,11,32);
        if(wide)text("VClip",52,26,21,INK,true,90);
        railButton(0,80);
        navigation("Media library","Media library",134,page==1&&!screenshots(),()->collection("All media"));
        navigation("edit","Video editor",188,false,()->editor(false));
        int gap=Math.min(54,(H-430)/4);
        for(int i=2;i<=4;i++)railButton(i,188+(i-1)*gap);
        int shots=188+4*gap;
        navigation("photo","Screenshots",shots,page==1&&screenshots(),()->collection("Images"));
        var cfg=engine.settings();
        int disk=H-194;
        boolean hot=hit(4,disk-19,rail-8,65,"Storage · "+bytes(index.free())+" free",()->navigate(5));
        long limit=cfg.maxStorageBytes;
        double capacity=limit>0?limit:index.used()+(double)index.free();
        int angle=capacity<=0||index.used()==0||(index.free()<0&&limit==0)?0:Math.max(2,(int)(360*Math.min(1,index.used()/capacity)));
        var stroke=g.getStroke();
        g.setStroke(new BasicStroke(3,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
        g.setColor(new Color(EDGE));g.drawOval(20,disk-9,18,18);
        g.setColor(new Color(angle>324?RED:accent));g.drawArc(20,disk-9,18,18,90,-angle);
        g.setStroke(stroke);
        if(wide){
            text("Storage",50,disk,14,page==5?accent:hot?INK:GRAY,true,104);
            text(bytes(index.used())+" in clips",18,disk+25,13,MUTED,false,rail-22);
        }else{
            center(bytes(index.used()).replace(" MiB","M").replace(" GiB","G"),3,disk+24,52,11,hot?INK:GRAY,true);
            center("Clips",3,disk+38,52,11,GRAY,false);
        }
        if(page==5)round(0,disk-10,3,22,2,accent);
        railButton(7,H-127);
        navigation("keys","Keybinds",H-83,false,controls);
        railButton(6,H-34);
        hit(6,6,wide?103:46,42,"About VClip",()->navigate(7));
        if(W>=1140)iconButton("expand",wide?"Collapse sidebar":"Expand sidebar",wide?rail-43:W-330,11,()->expanded=!wide);
        int dx=rail-58;
        historyArrow(58+dx,"left","Back",back,forward);
        historyArrow(90+dx,"right","Forward",forward,back);
        var live=engine.live();
        String status=engine.status();
        if(status.equals("Active"))pulse(138+dx,27,accent);
        else dot(138+dx,27,8,cfg.recordingEnabled?0xffc86a:GRAY);
        String detail=(cfg.desktopCapture?"Desktop · ":"Replay · ")+status;
        String label=length(detail,14,false)<=141?detail:status;
        dropdown(150+dx,174,label,detail,()->choose("Instant replay",
            List.of(draft.recordingEnabled?"Disable replay":"Enable replay","Capture source","Recording settings"),"",action->{
                if(action.equals("Recording settings"))navigate(2);
                else if(action.equals("Capture source"))sourceMenu();
                else {draft.recordingEnabled=!draft.recordingEnabled;edited=true;}
            }));
        int keyWidth=Math.clamp(length(binding,13,true)+12,26,Math.min(96,W-894-dx));
        int key=336+dx;
        if(hit(key-4,10,keyWidth+8,34,"Change keybindings",controls))round(key-4,10,keyWidth+8,34,6,EDGE);
        round(key,14,keyWidth,26,6,LINE);
        center(binding,key+2,27,keyWidth-4,13,INK,true);
        int clip=key+keyWidth+3;
        dropdown(clip,99,"Clip "+draft.clipDurationSeconds+"s","Clip duration",this::durationMenu);
        var profile=edited||live==null?draft:live.video().cfg;
        dropdown(clip+111,137,profile.height()+"p  "+profile.fps+"fps","Resolution and frame rate",this::profileMenu);
        iconButton("search","Search media",W-285,11,this::searchMedia);
        iconButton("Media library","Media library",W-242,11,()->collection("All media"));
        iconButton("Audio","Audio settings",W-199,11,()->navigate(3));
        boolean busy=engine.saving();
        // Keep the hit area and label between the audio and close buttons.
        int save=W-161,saveWidth=114;
        boolean hover=hit(save,11,saveWidth,32,busy?"Cancel the current save":"Save buffered gameplay",busy?engine::cancel:engine::save);
        round(save,11,saveWidth,32,7,busy?RED:hover?tint(accent,blend(accent,INK,.32)):accent);
        icon(busy?"close":"save",save+8,19,16,BLACK);
        text(busy?"Cancel":"Save clip",save+30,27,14,BLACK,true,saveWidth-36);
        iconButton("close","Close",W-42,11,this::escape);
        if(page>0){
            icon(ICONS[page],x,60,17,accent);
            text(page==1&&screenshots()?"Screenshots":PAGES[page],x+25,68,15,INK,true,w-25);
        }
        double progress=Math.min(1,(System.nanoTime()-transition)/180000000.);
        if(previousPage!=page&&progress<1)round(rail,53,(int)((W-rail)*progress),2,1,blend(accent,CHROME,progress));
    }
}
