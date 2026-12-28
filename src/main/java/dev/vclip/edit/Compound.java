package dev.vclip.edit;

import java.util.*;
import static dev.vclip.edit.Cut.*;

/**
 * A compound is stored inline. Its members occupy real parent lanes, so mixing, layer order,
 * media verification and export all use exactly the same graph before and after grouping.
 * No path or project ID is followed. The local view cannot contain further references.
 */
public record Compound(int id,long origin) {
    private static final int BASE=1<<30;
    public static boolean member(Part p){return p!=null&&p.group()>=BASE;}
    public static Cut create(Cut parent,Set<Integer> selected){
        if(selected.size()<2)throw new IllegalArgumentException("Select at least two clips");
        var ids=new HashSet<Integer>();
        parent.parts().forEach(p->ids.add(p.group()));
        int id=BASE;
        while(ids.contains(id))id++;
        var all=new ArrayList<>(parent.parts());
        for(int i:selected){
            var p=all.get(i);
            if(p.group()!=0)throw new IllegalArgumentException("Ungroup the selection before making a compound");
            if(parent.tracks().get(p.lane()).locked())throw new IllegalArgumentException("Unlock selected tracks");
            all.set(i,p.link(id));
        }
        return copy(parent,all,parent.markers());
    }
    private static Cut copy(Cut cut,List<Part> parts,List<Long> markers){
        return new Cut(cut.version(),cut.fps(),cut.tracks(),parts,markers,cut.output(),cut.masterDb());
    }
    public static Compound open(Cut parent,int selected){
        var part=parent.parts().get(selected);
        if(!member(part))throw new IllegalArgumentException("Select a compound");
        long start=parent.parts().stream().filter(p->p.group()==part.group()).mapToLong(Part::start).min().orElseThrow();
        return new Compound(part.group(),start);
    }
    public Cut isolate(Cut parent){
        var parts=parent.parts().stream().filter(p->p.group()==id)
                .map(p->p.place(p.lane(),p.start()-origin).link(0)).toList();
        var marks=parent.markers().stream().filter(t->t>=origin).map(t->t-origin).toList();
        return copy(parent,parts,marks);
    }
    public Cut embed(Cut parent,Cut child){
        var parts=new ArrayList<Part>();
        for(var p:parent.parts())if(p.group()!=id)parts.add(p);
        for(var p:child.parts()){
            if(p.group()!=0)throw new IllegalArgumentException("Finish the current compound before grouping");
            parts.add(p.place(p.lane(),p.start()+origin).link(id));
        }
        var markers=new ArrayList<Long>();
        for(var t:parent.markers())if(t<origin)markers.add(t);
        for(var t:child.markers())markers.add(t+origin);
        return copy(child,parts,markers);
    }
}
