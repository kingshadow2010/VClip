package dev.vclip.edit;

import java.util.List;
import static dev.vclip.edit.Cut.*;
import static dev.vclip.edit.Cut.Param.SCALE;

/** FFmpeg reverse retains its entire input. Limit the number of scaled YUV
 * frames across every simultaneous layer before creating a decoder. This
 * bounds the filter payload, separate from decoder and encoder workspaces. */
final class Reverse {
    private Reverse(){}
    static final long BUDGET=160L*1024*1024;

    static int peak(Part p){
        return p.keys().stream().filter(k->k.param()==SCALE).mapToInt(Key::value).max().orElse(p.value(SCALE));
    }
    static long frames(long ticks,int fps){
        return Math.max(1,Math.ceilDiv(ticks*fps,SECOND));
    }
    static long nextFrame(Cut cut,List<Part> parts,long seek,long first,long next,long stop,
                          int fps,int width,int height,boolean single){
        long start=seek+first*SECOND/fps;
        for(var p:parts){
            if(p.end()<=start)continue;
            if(p.start()>=stop)return next;
            // Skip the preceding forward footage in one batch. Even a cut
            // between two frame boundaries must fit in the following batch.
            long before=(p.start()-seek)*fps/SECOND;
            if(before>first)return before;
            long count=Math.min(next-first,single?Math.max(1,fps/6):fps*2);
            while(count>0){
                long end=Math.min(stop,seek+(first+count)*SECOND/fps);
                if(bytes(cut,parts,start,end,fps,width,height)<=BUDGET)return first+count;
                count/=2;
            }
            throw new IllegalArgumentException("Reverse layers exceed the frame budget · lower resolution or layer scale");
        }
        return next;
    }
    private static long bytes(Cut cut,List<Part> parts,long start,long end,int fps,int w,int h){
        long total=0;
        for(var p:parts){
            if(p.start()>=end)break;
            if(p.end()<=start||!video(p.lane())||cut.tracks().get(p.lane()).hidden())continue;
            int size=peak(p);
            long frame=(w*size/100+64L)*(h*size/100+64L)*3/2;
            long ticks=p.sourceAt(Math.min(p.end(),end))-p.sourceAt(Math.max(p.start(),start));
            total+=frame*frames(ticks,fps);
        }
        return total;
    }
}
