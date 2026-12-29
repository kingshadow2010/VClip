package dev.vclip.gui;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;

/** The time display is the only text that changes on every ordinary preview frame.
 * Keep the same fonts and physical pixel scale as the surrounding Studio canvas. */
final class PlaybackClock extends Canvas {
    static final int X=470, HEIGHT=24;
    private final BufferedImage raster;
    private final int width;
    private long last=-1,total=-1;

    static int width(int screen){return Math.min(260,screen-734);}
    static int top(int screen){return screen-282-HEIGHT/2;}
    PlaybackClock(int width,int pixelsWide,int pixelsHigh){
        this.width=width;
        raster=new BufferedImage(pixelsWide,pixelsHigh,BufferedImage.TYPE_INT_ARGB);
    }
    int[] update(long time,long duration){
        if(last==time&&total==duration)return null;
        var draw=raster.createGraphics();
        try{
            draw.scale(raster.getWidth()/(double)width,raster.getHeight()/(double)HEIGHT);
            begin(draw,-1,-1);
            round(0,0,width,HEIGHT,0,BG);
            text(VideoWorkspace.clock(time)+" / "+VideoWorkspace.clock(duration),0,HEIGHT/2,13,INK,true,width);
        }finally{g=null;draw.dispose();}
        int[] data=((DataBufferInt)raster.getRaster().getDataBuffer()).getData();
        for(int i=0;i<data.length;i++){
            int c=data[i];
            data[i]=(c&0xff00ff00)|((c&255)<<16)|((c>>16)&255);
        }
        last=time;
        total=duration;
        return data;
    }
}
