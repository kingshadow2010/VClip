package dev.vclip.gui;

import java.util.List;
import java.util.function.Consumer;

abstract class Dialogs extends Canvas {
    int W,H,scroll,maxScroll;
    private record Modal(String name,String hint,List<String> choices,Consumer<String> accept,String action){}
    Modal modal;
    private String value="",problem="";
    private boolean select;
    private int start;
    void edit(String name,String hint,String initial,Consumer<String> accept){
        modal=new Modal(name,hint,null,accept,"Done");
        value=initial;select=true;problem="";
    }
    void details(String title,String details){
        edit(title,"Press Ctrl+C to copy the full message",details,null);
    }
    void confirm(String title,String hint,String action,Runnable accept) {
        modal=new Modal(title,hint,List.of(),s->accept.run(),action);
        problem="";
    }
    void choose(String title,List<String> choices,String initial,Consumer<String> accept){
        if(choices.isEmpty()) {message("No available inputs","Enable a recording device and refresh the input list.");return;}
        modal=new Modal(title,"",choices,accept,"");
        value=initial;start=0;problem="";
    }
    void message(String title,String hint) {
        modal=new Modal(title,hint,List.of(),null,"OK");problem="";
    }
    public boolean editing(){return modal!=null && modal.choices==null;}
    public String selected(){return editing()&&select?value:"";}
    public void selectAll(){select=true;dirty=true;}
    public void input(String typed){
        if(!editing() || modal.accept==null)return;
        String next=(select?"":value)+typed.replaceAll("[\\p{Cntrl}]","");
        if(next.length()<=1024)value=next;
        select=false;dirty=true;
    }
    public void backspace(){
        if(!editing() || modal.accept==null)return;
        if(select)value="";
        else if(!value.isEmpty())value=value.substring(0,value.offsetByCodePoints(value.length(),-1));
        select=false;dirty=true;
    }
    public void submit(){
        if(activate())return;
        if(modal==null || (modal.choices!=null && !modal.choices.isEmpty()))return;
        Modal active=modal;
        modal=null;dirty=true;
        try { if(active.accept!=null)active.accept.accept(value.strip()); }
        catch(IllegalArgumentException ex){
            modal=active;
            problem=ex instanceof NumberFormatException?"Enter a valid number":ex.getMessage();
        }
    }
    public void wheel(double d){
        clearFocus();
        int step=d>0?-1:1;
        if(modal!=null){
            if(modal.choices!=null)start=Math.clamp(start+step,0,Math.max(0,modal.choices.size()-8));
        }else scroll=Math.clamp(scroll+step*62,0,maxScroll);
        dirty=true;
    }
    private Modal last;
    private long opened;
    void dialog(){
        resetHits();
        g.setColor(new java.awt.Color(3,4,10,193));g.fillRect(0,0,W,H);
        var m=modal;
        int count=m.choices==null?0:m.choices.size();
        int height=count>0?78+Math.min(8,count)*43+(count>8?44:0):editing()?232:175;
        int width=Math.min(W-80,580),left=(W-width)/2,y=(H-height)/2;
        if(last!=modal){
            last=modal;opened=System.nanoTime();
            animateUntil=Math.max(animateUntil,opened+140000000L);
        }
        double t=Math.min(1,(System.nanoTime()-opened)/140000000.);
        g.setColor(new java.awt.Color(0,0,0,(int)(t*60)));
        g.fillRoundRect(left-5,y-2,width+10,height+12,38,38);
        panel(left,y,width,height);
        rule(left+23,y+51,(int)((width-46)*(1-(1-t)*(1-t))),blend(LINE,accent,.38));
        text(m.name,left+24,y+32,19,INK,true,width-84);
        iconButton("close","Cancel",left+width-48,y+17,()->modal=null);
        if(count>0){
            for(int i=start;i<Math.min(start+8,count);i++){
                String v=m.choices.get(i);
                button(v,left+22,y+61+(i-start)*43,width-44,38,v.equals(value),()->{modal=null;m.accept.accept(v);});
            }
            if(count>8){
                if(start>0)iconButton("back","Previous",left+20,y+height-47,()->start=Math.max(0,start-8));
                center((start+1)+" – "+Math.min(count,start+8)+" of "+count,left,y+height-31,width,13,SUB,false);
                if(start+8<count)iconButton("next","More",left+width-52,y+height-47,()->start=Math.min(count-8,start+8));
            }
            return;
        }
        text(m.hint,left+24,y+69,14,SUB,false,width-48);
        if(editing()){
            round(left+24,y+94,width-48,41,8,select?blend(FIELD,accent,.15):FIELD);
            String display=m.accept==null?value:value+"│";
            int skip=0,end=display.length();
            while(skip<end){
                int mid=(skip+end)>>>1;
                if(length(display.substring(mid),15,false)>width-73)skip=mid+1;
                else end=mid;
            }
            text(display.substring(skip),left+36,y+114,15,INK,false,width-72);
            text(problem,left+24,y+151,13,RED,false,width-48);
        }
        if(m.accept!=null)button("Cancel",left+width-245,y+height-56,100,36,false,()->modal=null);
        button(m.action,left+width-134,y+height-56,110,36,true,this::submit);
    }
}
