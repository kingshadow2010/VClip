package dev.vclip.edit;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import javax.imageio.ImageIO;
import static dev.vclip.edit.Cut.*;

/** Project-owned text. Only rendered pixels enter FFmpeg, never user text or font paths. */
public record Title(String text,String family,int size,boolean bold,int rgb,int outline,
                    boolean shadow,int panel,int align,int baseline) {
    public Title {
        if(text==null||text.isBlank()||text.length()>2048||text.lines().count()>12||
                family==null||family.isBlank()||family.length()>100||size<12||size>300||rgb<0||rgb>0xffffff||
                outline<0||outline>16||panel<0||panel>100||align<0||align>2||baseline<0||baseline>100)
            throw new IllegalArgumentException("Invalid title style or text");
    }
    public static Title caption(String text){
        return new Title(text,"SansSerif",54,true,0xffffff,2,true,60,1,85);
    }
    public Title words(String value){return new Title(value,family,size,bold,rgb,outline,shadow,panel,align,baseline);}
    public Source source(){return new Source("Title.png",0,1,LIMIT,false,this);}
    public Part replace(Part p){
        return new Part(source(),p.lane(),p.start(),p.offset(),p.length(),p.settings(),p.keys(),p.group(),p.look());
    }
    void paint(Path path,int width,int height)throws IOException{
        BufferedImage image=new BufferedImage(width,height,BufferedImage.TYPE_INT_ARGB);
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
            for(String line:lines){
                int w=metrics.stringWidth(line);
                int x=align==0?width/16:align==1?(width-w)/2:width-width/16-w;
                if(!line.isBlank()){
                    if(panel!=0){
                        g.setColor(new Color(0,0,0,panel*255/100));
                        g.fillRoundRect(x-pad,y,w+2*pad,step,pad,pad);
                    }
                    var shape=new java.awt.font.TextLayout(line,font,ctx).getOutline(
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
                y+=step;
            }
            if(!ImageIO.write(image,"png",path.toFile()))throw new IOException("PNG writer unavailable");
        }finally{g.dispose();image.flush();}
    }
}
