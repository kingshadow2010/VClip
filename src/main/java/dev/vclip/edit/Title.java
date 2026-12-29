package dev.vclip.edit;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import javax.imageio.ImageIO;
import static dev.vclip.edit.Cut.*;

/** Project-owned text. Only rendered pixels enter FFmpeg, never user text or font paths. */
public record Title(String text,String family,int size,boolean bold,int rgb,int outline,
                    boolean shadow,int panel,int align,int baseline,int revealMs) {
    public Title(String text,String family,int size,boolean bold,int rgb,int outline,boolean shadow,
                 int panel,int align,int baseline){
        this(text,family,size,bold,rgb,outline,shadow,panel,align,baseline,0);
    }
    public Title {
        if(text==null||text.isBlank()||text.length()>2048||text.lines().count()>12||
                family==null||family.isBlank()||family.length()>100||size<12||size>300||rgb<0||rgb>0xffffff||
                outline<0||outline>16||panel<0||panel>100||align<0||align>2||baseline<0||baseline>100||revealMs<0||revealMs>60000)
            throw new IllegalArgumentException("Invalid title style or text");
    }
    public static Title caption(String text){
        return new Title(text,"SansSerif",54,true,0xffffff,2,true,60,1,85);
    }
    public Title words(String value){return new Title(value,family,size,bold,rgb,outline,shadow,panel,align,baseline,revealMs);}
    public Title typewriter(int ms){return new Title(text,family,size,bold,rgb,outline,shadow,panel,align,baseline,ms);}
    // The right half of a typewriter texture is an 8-bit reveal time in its red
    // channel. One still per layer, independent of the number of animation frames.
    private static int characters(String line){
        var it=java.text.BreakIterator.getCharacterInstance(java.util.Locale.ROOT);
        it.setText(line);
        int count=0;
        while(it.next()!=java.text.BreakIterator.DONE)count++;
        return count;
    }
    private static void clock(Graphics2D g,java.awt.font.TextLayout layout,String line,int x,int y,
                              int w,int h,int pad,int first,int total){
        var it=java.text.BreakIterator.getCharacterInstance(java.util.Locale.ROOT);
        it.setText(line);
        int n=first;
        for(int a=it.first(),b=it.next();b!=java.text.BreakIterator.DONE;a=b,b=it.next()){
            var bounds=layout.getLogicalHighlightShape(a,b).getBounds2D();
            int lo=(int)Math.round(bounds.getMinX()),hi=(int)Math.round(bounds.getMaxX());
            if(lo<=1)lo=-pad;
            if(hi>=w-1)hi=w+pad;
            g.setColor(new Color((int)Math.round(255.*++n/total),0,0));
            g.fillRect(x+lo,y,Math.max(1,hi-lo),h);
        }
    }
    public Source source(){return new Source("Title.png",0,1,LIMIT,false,this);}
    public Part replace(Part p){
        return new Part(source(),p.lane(),p.start(),p.offset(),p.length(),p.settings(),p.keys(),p.group(),p.look());
    }
    void paint(Path path,int width,int height)throws IOException{
        BufferedImage image=new BufferedImage(revealMs>0?2*width:width,height,BufferedImage.TYPE_INT_ARGB);
        Graphics2D g=image.createGraphics();
        try{
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS,RenderingHints.VALUE_FRACTIONALMETRICS_ON);
            var lines=text.split("\\R");
            float ratio=height/1080f;
            Font font=new Font(family,bold?Font.BOLD:Font.PLAIN,1).deriveFont(size*ratio);
            var ctx=g.getFontRenderContext();
            double longest=1;
            for(String line:lines)longest=Math.max(longest,font.getStringBounds(line,ctx).getWidth());
            double fit=Math.min(1,Math.min(width*.88/longest,height*.85/(lines.length*font.getSize2D()*1.25)));
            font=font.deriveFont((float)(font.getSize2D()*fit));
            var metrics=g.getFontMetrics(font);
            int step=metrics.getHeight(),box=step*lines.length;
            int y=Math.clamp(height*baseline/100-box/2,0,Math.max(0,height-box));
            int pad=Math.max(1,step/5);
            int first=0,total=revealMs==0?0:java.util.Arrays.stream(lines).mapToInt(Title::characters).sum();
            if(revealMs>0){
                g.setColor(Color.RED);
                g.fillRect(width,0,width,height);
            }
            for(String line:lines){
                int w=metrics.stringWidth(line);
                int x=align==0?width/16:align==1?(width-w)/2:width-width/16-w;
                if(!line.isBlank()){
                    if(panel!=0){
                        g.setColor(new Color(0,0,0,panel*255/100));
                        g.fillRoundRect(x-pad,y,w+2*pad,step,pad,pad);
                    }
                    var layout=new java.awt.font.TextLayout(line,font,ctx);
                    if(revealMs>0)clock(g,layout,line,width+x,y,w,step,pad,first,total);
                    var shape=layout.getOutline(
                            java.awt.geom.AffineTransform.getTranslateInstance(x,y+metrics.getAscent()));
                    if(shadow){
                        g.setColor(new Color(0,0,0,175));
                        g.fill(java.awt.geom.AffineTransform.getTranslateInstance(3*ratio,4*ratio).createTransformedShape(shape));
                    }
                    if(outline>0){
                        g.setStroke(new BasicStroke(2*outline*ratio,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
                        g.setColor(Color.BLACK);g.draw(shape);
                    }
                    g.setColor(new Color(rgb));g.fill(shape);
                }
                if(revealMs>0)first+=characters(line);
                y+=step;
            }
            if(!ImageIO.write(image,"png",path.toFile()))throw new IOException("PNG writer unavailable");
        }finally{g.dispose();image.flush();}
    }
}
