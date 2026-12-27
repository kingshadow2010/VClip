package dev.vclip.edit;

import java.util.*;
import static dev.vclip.edit.Cut.*;

/** Half-open, globally frame-aligned batches. The frame index never restarts at a cut. */
record Span(long from,long end,long first,long frames,long samples) {
    static List<Span> plan(Cut cut,long seek,int fps,int limit,boolean single){
        if(limit<1||seek<0||seek>=cut.duration())throw new IllegalArgumentException("Empty timeline");
        var sorted=cut.parts().stream().filter(p->!single||p.start()<=seek)
                .sorted(Comparator.comparingLong(Part::start)).toList();
        var result=new ArrayList<Span>();
        long cursor=seek,first=0,stop=cut.duration();
        while(cursor<stop){
            long end=stop,next=Math.ceilDiv((stop-seek)*fps,SECOND);
            int inputs=0;
            for(var p:sorted){
                if(p.end()<=cursor||++inputs<=limit)continue;
                next=(p.start()-seek)*fps/SECOND;
                end=seek+next*SECOND/fps;
                if(next<=first||end<=cursor)
                    throw new IllegalArgumentException("Too many layers in one frame · raise inputs per batch in Performance");
                break;
            }
            long samples=Math.round((end-seek)*48000./SECOND)-Math.round((cursor-seek)*48000./SECOND);
            result.add(new Span(cursor,end,first,single?1:next-first,samples));
            first=next;
            cursor=end;
        }
        return List.copyOf(result);
    }
}
