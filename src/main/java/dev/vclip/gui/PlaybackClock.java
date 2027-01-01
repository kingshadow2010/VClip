package dev.vclip.gui;


/** The time display is the only text that changes on every ordinary preview frame.
 * Keep the same fonts and physical pixel scale as the surrounding Studio canvas. */
final class PlaybackClock {
    static final int X=470, HEIGHT=StatusStrip.HEIGHT;
    private final StatusStrip strip;
    private long last=-1,total=-1;

    static int width(int screen){return Math.min(260,screen-734);}
    static int top(int screen){return screen-282-HEIGHT/2;}
    PlaybackClock(int width,int pixelsWide,int pixelsHigh){
        strip=new StatusStrip(width,pixelsWide,pixelsHigh);
    }
    int[] update(long time,long duration){
        if(last==time&&total==duration)return null;
        last=time;
        total=duration;
        return strip.update(VideoWorkspace.clock(time)+" / "+VideoWorkspace.clock(duration),true);
    }
}
