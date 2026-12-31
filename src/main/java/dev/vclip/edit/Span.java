package dev.vclip.edit;

import java.util.*;
import static dev.vclip.edit.Cut.*;

/** Half-open, globally frame-aligned batches. The frame index never restarts at a cut. */
record Span(long from,long end,long first,long frames,long samples) {
    static boolean visibleAt(Cut cut,Part p,long time){
        return p.start()<=time&&time<p.end()&&video(p.lane())&&!cut.tracks().get(p.lane()).hidden();
    }
    static List<Span> plan(Cut cut,long seek,int fps,int limit,boolean single){
        return plan(cut,seek,fps,limit,single,cut.output().width(),cut.output().height());
    }
    static List<Span> plan(Cut cut,long seek,int fps,int limit,boolean single,int width,int height){
        if(limit<1||seek<0||seek>=cut.duration())throw new IllegalArgumentException("Empty timeline");
        var sorted=cut.parts().stream().filter(p->!single||visibleAt(cut,p,seek))
                .sorted(Comparator.comparingLong(Part::start)).toList();
        var reverse=sorted.stream().filter(Part::reversed).toList();
        var result=new ArrayList<Span>();
        long cursor=seek,first=0,stop=cut.duration();
        int head=0;
        while(cursor<stop){
            while(head<sorted.size()&&sorted.get(head).end()<=cursor)head++;
            long end=stop,next=Math.ceilDiv((stop-seek)*fps,SECOND);
            int inputs=0;
            for(int i=head;i<sorted.size();i++){
                var p=sorted.get(i);
                if(p.end()<=cursor||++inputs<=limit)continue;
                next=(p.start()-seek)*fps/SECOND;
                end=seek+next*SECOND/fps;
                if(next<=first||end<=cursor)
                    throw new IllegalArgumentException("Too many layers in one frame · raise inputs per batch in Performance");
                break;
            }
            if(!reverse.isEmpty()){
                long bounded=Reverse.nextFrame(cut,reverse,seek,first,next,end,fps,width,height,single);
                if(bounded<next){
                    next=bounded;
                    end=seek+next*SECOND/fps;
                }
                if(result.size()>=8192)
                    throw new IllegalArgumentException("Too many reverse sections · shorten the sequence or reduce resolution");
            }
            long samples=Math.round((end-seek)*48000./SECOND)-Math.round((cursor-seek)*48000./SECOND);
            result.add(new Span(cursor,end,first,single?1:next-first,samples));
            if(single)break;
            first=next;
            cursor=end;
        }
        return List.copyOf(result);
    }
}
