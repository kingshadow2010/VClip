package dev.vclip.gui;

import java.awt.*;
import java.awt.geom.*;
import java.util.*;
import java.util.List;

/** A retained hit map and a cached, high DPI drawing surface. Coordinates are design pixels. */
abstract class Canvas {
    static final int BG=0x0d0f12, NAV=0x14161a, CARD=0x191c21, FIELD=0x282d34, LINE=0x30343b,
        INK=0xf5f7f9, SUB=0xc4cad2, MUTED=0xa0aab7, PURPLE=0x345043, LILAC=0xbaf65a,
        MINT=0x5be3c3, RED=0xff8793;
    Graphics2D g;
    int accent=LILAC;
    private long hoverSince;
    private double sx,sy;
    private double pixel(double value,double scale){return Math.rint(value*scale)/scale;}
    void rule(int x,int y,int w,int color){
        g.setColor(new Color(color));
        g.fill(new Rectangle2D.Double(pixel(x,sx),pixel(y,sy),pixel(x+w,sx)-pixel(x,sx),1/sy));
    }
    private boolean tooltipPending;
    boolean tooltipDue(){return tooltipPending&&System.nanoTime()-hoverSince>=350000000L;}
    static int blend(int a,int b,double p){
        int v=0;
        for(int shift=0;shift<=16;shift+=8)v|=(int)(((a>>shift)&255)*(1-p)+((b>>shift)&255)*p)<<shift;
        return v;
    }
    void meter(int x,int y,int w,int h,double fraction,int color){
        round(x,y,w,h,h/2,0x384147);
        int filled=(int)Math.round(w*Math.clamp(fraction,0,1));
        if(filled>0)round(x,y,filled,h,h/2,color);
    }
    void logo(int x,int y,int w){
        var tx=g.getTransform();
        g.translate(x,y);g.scale(w/32.,w/32.);
        g.setColor(new Color(blend(accent,INK,.38)));
        g.fillPolygon(new int[]{0,9,17,13,9},new int[]{4,4,20,28,22},5);
        g.setColor(new Color(accent));
        g.fillPolygon(new int[]{21,31,19,10},new int[]{4,4,28,28},4);
        g.setTransform(tx);
    }
    void pulse(int x,int y,int color){
        double wave=(1+Math.sin(System.nanoTime()/330000000.))/2;
        dot(x,y,16,blend(CARD,color,.1+.22*wave));
        dot(x,y,8,color);
    }
    int mx,my,clickX,clickY;
    boolean dirty=true;
    private int clipTop,clipBottom;
    private record Hit(Rectangle area,Runnable action){}
    private final List<Hit> hits=new ArrayList<>();
    private final Map<Integer,Font> fonts=new HashMap<>();
    private String previous="",hover="",tip="";
    private long changed;
    private int focus=-1;
    public void tab(boolean backwards){
        if(hits.isEmpty())return;
        focus=focus<0?(backwards?hits.size()-1:0):Math.floorMod(focus+(backwards?-1:1),hits.size());
        dirty=true;
    }
    void clearFocus(){focus=-1;}
    boolean activate(){
        if(focus<0||focus>=hits.size())return false;
        var action=hits.get(focus).action;
        clearFocus();resetHits();dirty=true;
        action.run();
        return true;
    }
    long animateUntil;

    void begin(Graphics2D draw, int mouseX,int mouseY) {
        g=draw; mx=mouseX; my=mouseY;
        var transform=g.getTransform();
        sx=transform.getScaleX();sy=transform.getScaleY();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS,RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        resetHits();
        clipTop=0; clipBottom=9999; dirty=false;
        previous=hover; hover="";
    }
    void resetHits(){ hits.clear(); tip=""; }
    void clip(int x,int top,int w,int bottom){
        clipTop=top;clipBottom=bottom;
        g.setClip(x,top,w,bottom-top);
    }
    public void click(int x,int y) {
        clickX=x;clickY=y;
        clearFocus();
        for(int i=hits.size()-1;i>=0;i--) if(hits.get(i).area.contains(x,y)){
            Runnable action=hits.get(i).action;
            dirty=true;
            hits.clear();
            action.run();
            return;
        }
    }
    boolean hit(int x,int y,int w,int h,String hint,Runnable action) {
        if(action==null || y+h<=clipTop || y>=clipBottom) return false;
        var box=new Rectangle(x,Math.max(y,clipTop),w,Math.min(y+h,clipBottom)-Math.max(y,clipTop));
        hits.add(new Hit(box,action));
        if(!box.contains(mx,my)) return false;
        hover=x+"-"+y;
        if(!hover.equals(previous)&&previous.isEmpty())changed=System.nanoTime();
        tip=hint;
        return true;
    }
    int tint(int a,int b){
        double p=Math.clamp((System.nanoTime()-changed)/125000000.0,.32,1);
        int v=0;
        for(int shift=0;shift<=16;shift+=8) v|=(int)(((a>>shift)&255)*(1-p)+((b>>shift)&255)*p)<<shift;
        return v;
    }
    void tooltip(int W,int H){
        tooltipPending=false;
        if(focus>=0 && focus<hits.size()){
            var a=hits.get(focus).area;
            g.setColor(new Color(accent));
            g.setStroke(new BasicStroke(2));
            g.drawRoundRect(a.x-2,a.y-2,a.width+4,a.height+4,16,16);
            return;
        }
        // Only animate the topmost hit, even when an icon sits inside a clickable card.
        if(!hover.equals(previous)){
            hoverSince=changed=System.nanoTime();
            animateUntil=Math.max(animateUntil,changed+125000000L);
        }
        tooltipPending=!tip.isEmpty()&&System.nanoTime()-hoverSince<350000000L;
        if(tip.isEmpty()||tooltipPending)return;
        int w=Math.min(length(tip,13,false)+24,W-40);
        int x=Math.clamp(mx-w/2,10,W-w-10),y=my>50?my-41:my+21;
        round(x,y,w,30,8,0x343a40);
        text(tip,x+12,y+15,13,INK,false,w-24);
    }
    void round(int x,int y,int w,int h,int r,int color){
        g.setColor(new Color(color==LILAC?accent:color));
        if(r==0)g.fillRect(x,y,w,h);
        else g.fillRoundRect(x,y,w,h,r*2,r*2);
    }
    void panel(int x,int y,int w,int h){
        round(x,y+3,w,h,14,0x090a0c);
        round(x,y,w,h,14,LINE);
        round(x+1,y+1,w-2,h-2,13,CARD);
    }
    void dot(int x,int y,int d,int c){g.setColor(new Color(c));g.fillOval(x-d/2,y-d/2,d,d);}
    Font font(int size,boolean bold){
        return fonts.computeIfAbsent(size*2+(bold?1:0),i->new Font(
            System.getProperty("os.name").startsWith("Windows")?"Segoe UI":"SansSerif",bold?Font.BOLD:Font.PLAIN,size));
    }
    int length(String s,int size,boolean bold){return g.getFontMetrics(font(size,bold)).stringWidth(s);}
    void text(String s,int x,int cy,int size,int c,boolean bold,int max) {
        if(s==null || max<=0) return;
        g.setFont(font(size,bold));
        FontMetrics m=g.getFontMetrics();
        s=s.replace('\n',' ').replace('\r',' ');
        if(m.stringWidth(s)>max){
            int l=0,r=s.length();
            while(l<r){int mid=(l+r+1)/2;if(m.stringWidth(s.substring(0,mid)+"…")<=max)l=mid;else r=mid-1;}
            s=s.substring(0,l)+"…";
        }
        g.setColor(new Color(c==LILAC?accent:c));g.drawString(s,(float)pixel(x,sx),
                (float)pixel(cy+(m.getAscent()-m.getDescent())*.5,sy));
    }
    void center(String s,int x,int cy,int w,int size,int c,boolean bold){
        text(s,x+Math.max(0,(w-length(s,size,bold))/2),cy,size,c,bold,w);
    }
    void button(String s,int x,int y,int w,int h,boolean primary,Runnable action){
        boolean hot=hit(x,y,w,h,"",action);
        int bg=primary&&action!=null?accent:FIELD;
        round(x,y,w,h,9,hot?tint(bg,primary?blend(accent,INK,.30):0x3a4148):bg);
        center(s,x+6,y+h/2,w-12,14,action==null?MUTED:primary?BG:INK,true);
    }
    void iconButton(String id,String label,int x,int y,Runnable action) {
        boolean hot=hit(x,y,32,32,label,action);
        if(hot)round(x,y,32,32,8,tint(CARD,FIELD));
        icon(id,x+7,y+7,18,hot?(id.equals("trash")?RED:INK):SUB);
    }
    private void path(int... p){
        var line=new Path2D.Double();
        line.moveTo(p[0],p[1]);
        for(int i=2;i<p.length;i+=2)line.lineTo(p[i],p[i+1]);
        g.draw(line);
    }
    void icon(String id,int x,int y,int size,int c){
        var transform=g.getTransform();g.translate(pixel(x,sx),pixel(y,sy));
        double edge=Math.rint(size*Math.min(sx,sy));
        g.scale(edge/(24*sx),edge/(24*sy));
        var stroke=g.getStroke();
        g.setColor(new Color(c==LILAC?accent:c));g.setStroke(new BasicStroke(1.85f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
        switch(id){
            case "sort" -> {path(3,5,21,5);path(3,12,15,12);path(3,19,9,19);}
            case "expand" -> {g.drawRoundRect(2,4,20,16,4,4);path(9,5,9,19);}
            case "check" -> path(4,12,10,18,21,6);
            case "list" -> {for(int i=5;i<=19;i+=7){path(3,i,4,i);path(9,i,21,i);}}
            case "refresh" -> {g.drawArc(3,3,18,18,45,282);path(19,2,19,7,14,7);}
            case "time" -> {g.drawOval(2,2,20,20);path(12,6,12,12,16,14);}
            case "external" -> {path(12,4,20,4,20,12);path(20,4,9,15);path(7,5,4,5,4,20,19,20,19,17);}
            case "favorite" -> path(12,2,15,9,22,9,17,14,18,21,12,18,6,21,7,14,2,9,9,9,12,2);
            case "camera" -> {path(2,7,7,7,9,4,15,4,17,7,22,7,22,20,2,20,2,7);g.drawOval(8,9,8,8);}
            case "about" -> {g.drawOval(2,2,20,20);g.fillOval(11,6,3,3);path(10,12,12,12,12,17,14,17);}
            case "monitor" -> {g.drawRoundRect(2,4,20,13,3,3);path(12,17,12,21);path(8,21,16,21);}
            case "home" -> g.fillPolygon(new int[]{2,12,22,20,20,14,14,10,10,4,4},new int[]{10,2,10,11,21,21,14,14,21,21,11},11);
            case "film" -> {g.fillRoundRect(2,10,20,12,4,4);path(3,8,21,4);path(3,8,3,5,20,2,21,4);path(8,4,10,6);path(14,3,16,5);}
            case "search" -> {g.drawOval(3,3,13,13);path(15,15,21,21);}
            case "down" -> path(5,9,12,16,19,9);
            case "left" -> {path(19,12,5,12);path(11,6,5,12,11,18);}
            case "right" -> {path(5,12,19,12);path(13,6,19,12,13,18);}
            case "photo" -> {g.drawRoundRect(2,4,20,16,4,4);g.fillOval(6,7,4,4);path(3,17,8,13,11,16,16,10,22,16);}
            case "edit" -> {path(3,21,4,15,16,3,21,8,9,20,3,21);path(13,6,18,11);}
            case "gear" -> {
                for(int i=0;i<8;i++){g.fillRoundRect(10,1,4,6,2,2);g.rotate(Math.PI/4,12,12);}
                g.setStroke(new BasicStroke(4.5f));g.drawOval(6,6,12,12);
            }
            case "Overview" -> { for(int i:new int[]{3,14}) for(int j:new int[]{3,14}) g.drawRoundRect(i,j,7,7,3,3); }
            case "Media library","My Clips" -> {g.drawRoundRect(2,7,20,14,4,4);path(5,3,19,3);path(10,11,15,14,10,17,10,11);}
            case "Recording" -> {g.drawOval(2,2,20,20);g.fillOval(8,8,8,8);}
            case "mic" -> {g.drawRoundRect(9,2,6,13,6,6);g.drawArc(5,5,14,13,180,180);path(12,18,12,22);path(9,22,15,22);}
            case "Audio" -> {for(int i=0;i<5;i++){int v=new int[]{3,7,10,5,2}[i];path(2+5*i,12-v,2+5*i,12+v);}}
            case "Performance" -> {g.drawArc(2,4,20,20,-28,236);path(12,14,17,9);g.fillOval(10,12,4,4);}
            case "Storage" -> {path(2,15,5,5,19,5,22,15);g.drawRoundRect(2,13,20,7,4,4);path(6,16,8,16);}
            case "Settings" -> {for(int i=0;i<3;i++){int a=6+i*6,b=i==1?8:16;path(3,a,b-3,a);path(b+3,a,21,a);g.drawOval(b-2,a-2,4,4);}}
            case "more" -> {for(int i=5;i<20;i+=7)g.fillOval(i-2,10,4,4);}
            case "trash" -> {path(3,6,21,6);path(9,3,15,3);path(5,6,7,21,17,21,19,6);path(10,10,10,17);path(14,10,14,17);}
            case "folder" -> path(2,19,2,5,9,5,12,8,22,8,22,19,2,19);
            case "close" -> {path(6,6,18,18);path(6,18,18,6);}
            case "back" -> path(15,5,8,12,15,19);
            case "next" -> path(9,5,16,12,9,19);
            case "play" -> g.fillPolygon(new int[]{6,20,6},new int[]{3,12,21},3);
            case "save" -> {path(12,3,12,15);path(7,10,12,15,17,10);path(3,15,3,21,21,21,21,15);}
            case "keys" -> {g.drawRoundRect(1,5,22,14,4,4);for(int i=5;i<22;i+=4)path(i,10,i,11);path(8,15,16,15);}
        }
        g.setTransform(transform);g.setStroke(stroke);
    }
}
