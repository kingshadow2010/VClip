package dev.vclip.gui;

import java.awt.image.BufferedImage;
import java.util.List;
import static dev.vclip.gui.Canvas.*;

/** Scopes sample the displayed RGB preview. They are never part of capture or export. */
final class VideoScopes {
    private static final List<String> MODES=List.of("Histogram","Waveform","RGB parade","Vectorscope");
    private static final int W=240,H=144;
    private final int[] counts=new int[W*H*3],row=new int[960];
    private final BufferedImage plot=new BufferedImage(W,H,BufferedImage.TYPE_INT_RGB);
    private int mode=2;
    private dev.vclip.edit.Monitor.Frame last;
    private void point(int channel,int x,int y){
        counts[(Math.clamp(y,0,H-1)*W+Math.clamp(x,0,W-1))*3+channel]++;
    }
    private void sample(BufferedImage frame){
        java.util.Arrays.fill(counts,0);
        int width=frame.getWidth(),height=frame.getHeight();
        int step=Math.max(1,width/240);
        int[] line=width<=row.length?row:new int[width];
        for(int y=0;y<height;y+=step){
            frame.getRGB(0,y,width,1,line,0,width);
            for(int x=0;x<width;x+=step){
                int rgb=line[x],r=(rgb>>16)&255,g=(rgb>>8)&255,b=rgb&255;
                int luma=(54*r+183*g+19*b)>>8;
                switch(mode){
                    case 0->{point(0,r*W/256,0);point(1,g*W/256,0);point(2,b*W/256,0);}
                    case 1->point(1,x*W/width,H-1-luma*H/256);
                    case 2->{
                        int px=x*W/width/3;
                        point(0,px,H-1-r*H/256);point(1,px+W/3,H-1-g*H/256);point(2,px+2*W/3,H-1-b*H/256);
                    }
                    case 3->point(1,W/2+(int)((b-luma)*H/475.),H/2-(int)((r-luma)*H/403.));
                }
            }
        }
        if(mode==0){
            int max=1;
            for(int i=0;i<W*3;i++)max=Math.max(max,counts[i]);
            for(int i=0;i<W*3;i++){
                int top=H-(int)Math.round(H*Math.log1p(counts[i])/Math.log1p(max));
                for(int y=0;y<H;y++)counts[y*W*3+i]=y>=top?6:0;
            }
        }
        for(int i=0;i<W*H;i++){
            int r=level(counts[i*3]),g=level(counts[i*3+1]),b=level(counts[i*3+2]);
            int grid=(i/W%36==0||i%W%80==0||(mode==3&&i%W==W/2))?0x263033:0x0b1014;
            if(mode==1||mode==3){b=g*4/5;r=g/2;}
            plot.setRGB(i%W,i/W,grid+(r<<16)+(g<<8)+b);
        }
    }
    private static int level(int hits){return Math.min(200,(int)(Math.sqrt(hits)*68));}
    void draw(Studio ui,dev.vclip.edit.Monitor.Frame frame,int width,int bottom){
        ui.panel(16,100,width,bottom-100);
        ui.button(MODES.get(mode),27,111,width-22,29,false,()->
            ui.choose("Preview scope",MODES,MODES.get(mode),value->{mode=MODES.indexOf(value);last=null;}));
        ui.icon("down",width-22,118,15,SUB);
        if(frame==null){ui.center("Waiting for preview",26,169,width-20,12,SUB,false);return;}
        if(last!=frame){sample(frame.image());last=frame;}
        int w=Math.min(width-22,(bottom-176)*W/H),h=w*H/W;
        ui.g.drawImage(plot,16+(width-w)/2,149,w,h,null);
        ui.text(switch(mode){
            case 0->"RGB   /   log count";case 1->"Luma   /   0–255";case 2->"R             G             B";
            default->"Cb × Cr   /   preview";
        },29,164+h,12,SUB,true,width-26);
        if(202+h<bottom)ui.text("Sampled from preview",29,191+h,12,MUTED,false,width-26);
    }
}
