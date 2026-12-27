package dev.vclip.gui;

import dev.vclip.storage.Library;
import java.awt.*;
import java.util.ArrayDeque;
import java.util.List;

/** Shared desktop navigation. Toolbar edits go through the same staged settings as Recording. */
abstract class StudioShell extends Preferences {
    static final int BLACK=0x0d0f12, CHROME=0x15181b, GRAY=0xa5afb7, EDGE=0x32373b;
    private static final String[] PAGES={"Home","Media library","Recording","Audio","Performance","Storage","Settings","About"};
    private static final String[] ICONS={"home","film","Recording","Audio","Performance","Storage","gear","about"};
    private final ArrayDeque<Integer> back=new ArrayDeque<>(),forward=new ArrayDeque<>();

    abstract void projects();
    abstract void collection(String name);
    abstract void editor(boolean photo);
    long transition;
    private int previousPage;
    abstract void searchMedia();
    abstract void escape();

    void navigate(int target){
        if(target!=page){
            if(back.size()==32)back.removeFirst();
            back.addLast(page);
            forward.clear();
        }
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

    private void historyArrow(int left,String icon,String hint,ArrayDeque<Integer> from,ArrayDeque<Integer> to){
        boolean hot=!from.isEmpty()&&hit(left,11,32,32,hint,()->{
            to.addLast(page);
            showPage(from.removeLast());
        });
        icon(icon,left+7,18,18,from.isEmpty()?0x565656:hot?INK:GRAY);
    }

    private void railButton(int index,int cy){
        boolean hot=hit(6,cy-21,46,42,PAGES[index],()->navigate(index));
        if(hot||page==index)round(8,cy-20,42,40,11,page==index?blend(CHROME,accent,.12):tint(CHROME,EDGE));
        if(page==index)round(0,cy-12,3,24,2,accent);
        icon(ICONS[index],18,cy-11,22,page==index?accent:hot?INK:GRAY);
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
        if(hot)round(left,10,width,34,7,0x292929);
        text(title,left+8,27,14,hot?INK:0xc3c3c5,false,width-33);
        icon("down",left+width-21,20,15,GRAY);
    }

    void desktop(Library.Index index,String binding){
        x=82;w=W-x-24;
        round(0,0,W,H,0,CHROME);
        round(58,54,W-46,H-42,12,page==0?BLACK:BG);
        g.setColor(new Color(accent));
        g.fillPolygon(new int[]{13,21,29,37,45,33,25},new int[]{16,16,31,16,16,39,39},7);
        railButton(0,80);
        railButton(1,134);
        if(hit(6,167,46,42,"Video editor",()->editor(false)))round(8,168,42,40,10,tint(CHROME,EDGE));
        icon("edit",18,177,22,GRAY);
        int gap=Math.min(54,(H-380)/5);
        for(int i=2;i<=4;i++)railButton(i,188+(i-1)*gap);
        int shots=188+4*gap;
        if(hit(6,shots-21,46,42,"Screenshots",()->collection("Images")))round(8,shots-20,42,40,10,tint(CHROME,EDGE));
        icon("photo",18,shots-11,22,GRAY);
        var cfg=engine.settings();
        int disk=H-194;
        boolean hot=hit(4,disk-19,50,65,"Storage · "+bytes(index.free())+" free",()->navigate(5));
        long limit=cfg.maxStorageBytes;
        double capacity=limit>0?limit:index.used()+(double)index.free();
        int angle=capacity<=0||index.used()==0||(index.free()<0&&limit==0)?0:Math.max(2,(int)(360*Math.min(1,index.used()/capacity)));
        g.setStroke(new BasicStroke(3,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
        g.setColor(new Color(EDGE));g.drawOval(20,disk-9,18,18);
        g.setColor(new Color(angle>324?RED:accent));g.drawArc(20,disk-9,18,18,90,-angle);
        center(bytes(index.used()).replace(" MiB","M").replace(" GiB","G"),3,disk+24,52,11,hot?INK:GRAY,true);
        center("Clips",3,disk+38,52,11,GRAY,false);
        if(page==5)round(0,disk-10,3,22,2,accent);
        railButton(7,H-127);
        hit(6,6,46,42,"About VClip",()->navigate(7));
        iconButton("keys","Keybinds",13,H-105,controls);
        railButton(6,H-34);

        historyArrow(58,"left","Back",back,forward);
        historyArrow(90,"right","Forward",forward,back);
        var live=engine.live();
        String status=engine.status();
        if(status.equals("Active"))pulse(138,27,accent);
        else dot(138,27,8,cfg.recordingEnabled?0xffc86a:GRAY);
        dropdown(146,176,cfg.desktopCapture?"Desktop · "+status:status,"Replay · "+status,()->choose("Instant replay",
            List.of(draft.recordingEnabled?"Disable replay":"Enable replay","Capture source","Recording settings"),"",action->{
                if(action.equals("Recording settings"))navigate(2);
                else if(action.equals("Capture source"))sourceMenu();
                else {draft.recordingEnabled=!draft.recordingEnabled;edited=true;}
            }));
        int keyWidth=Math.clamp(length(binding,13,true)+12,26,Math.min(96,W-894));
        int key=336;
        if(hit(key-4,10,keyWidth+8,34,"Change keybindings",controls))round(key-4,10,keyWidth+8,34,6,EDGE);
        round(key,14,keyWidth,26,5,0x303030);
        center(binding,key+2,27,keyWidth-4,13,INK,true);
        int clip=key+keyWidth+3;
        dropdown(clip,99,"Clip "+draft.clipDurationSeconds+"s","Clip duration",this::durationMenu);
        var profile=edited||live==null?draft:live.video().cfg;
        dropdown(clip+111,137,profile.height()+"p  "+profile.fps+"fps","Resolution and frame rate",this::profileMenu);
        iconButton("search","Search media",W-285,11,this::searchMedia);
        iconButton("Media library","Media library",W-242,11,()->collection("All media"));
        iconButton("Audio","Audio settings",W-199,11,()->navigate(3));
        boolean busy=engine.saving();
        int save=W-155;
        boolean hover=hit(save,11,104,32,busy?"Cancel the current save":"Save buffered gameplay",busy?engine::cancel:engine::save);
        round(save,11,104,32,7,busy?RED:hover?tint(accent,blend(accent,INK,.32)):accent);
        icon(busy?"close":"save",save+10,18,18,BLACK);
        text(busy?"Cancel":"Save clip",save+35,27,14,BLACK,true,67);
        iconButton("close","Close",W-42,11,this::escape);
        if(page>0)text(PAGES[page],x,68,14,SUB,true,w);
        double progress=Math.min(1,(System.nanoTime()-transition)/180000000.);
        if(previousPage!=page&&progress<1)round(58,53,(int)((W-58)*progress),2,1,blend(accent,CHROME,progress));
    }
}
