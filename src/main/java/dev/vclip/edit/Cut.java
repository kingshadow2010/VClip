package dev.vclip.edit;

import dev.vclip.storage.*;
import java.util.*;

/** Timeline time is integral. Every supported frame rate divides the timebase exactly. */
public record Cut(int version, int fps, List<Track> tracks, List<Part> parts, List<Long> markers) {
    public static final long SECOND=120_000, LIMIT=SECOND*3600;
    public static final List<String> LANES=List.of("V1","V2","A1","A2");
    public enum Param {
        SPEED(50,200,100), VOLUME(0,300,100), FADE_IN(0,5000,0), FADE_OUT(0,5000,0),
        SCALE(10,200,100), X(-100,100,0), Y(-100,100,0), ROTATE(0,3,0), FLIP_X(0,1,0), FLIP_Y(0,1,0),
        CROP(0,40,0), BRIGHTNESS(-100,100,0), CONTRAST(0,200,100), SATURATION(0,300,100),
        GAMMA(10,300,100), BLUR(0,20,0), SHARPEN(0,5,0), VIGNETTE(0,1,0), NOISE_REDUCTION(0,1,0);
        public final int min,max,initial;
        Param(int a,int b,int c){min=a;max=b;initial=c;}
    }
    public record Track(boolean locked,boolean hidden,boolean mute,boolean solo) {}
    public record Source(String path,long modified,long bytes,long duration,boolean audio) {
        public Source {
            require(path!=null&&path.length()<=4096&&duration>0&&duration<=LIMIT&&bytes>0,"Invalid source");
        }
        public static Source from(Storage.Entry e,MediaInfo info){
            require(info!=null&&info.width()>0&&info.height()>0&&(long)info.width()*info.height()<=16777216,
                    "Unsupported source dimensions");
            return new Source(e.path().toString(),e.modified(),e.bytes(),Catalog.still(e.path())?5*SECOND:Math.round(info.duration()*SECOND),info.audio());
        }
    }
    public record Part(Source source,int lane,long start,long offset,long length,Map<Param,Integer> settings) {
        public Part {
            settings=Map.copyOf(settings);
            settings.forEach((p,v)->require(v>=p.min&&v<=p.max,"Invalid "+p));
            int speed=settings.getOrDefault(Param.SPEED,100);
            require(lane>=0&&lane<4&&start>=0&&start<LIMIT&&length>0&&length<=LIMIT-start
                &&offset>=0&&offset<source.duration&&offset+Math.round(length*speed/100.)<=source.duration+1,
                "Outside media or timeline");
            require(lane<2||source.audio,"Source has no audio");
        }
        public long end(){return start+length;}
        public int value(Param p){return settings.getOrDefault(p,p.initial);}
        public long sourceAt(long time){return offset+Math.round((time-start)*value(Param.SPEED)/100.);}
        public Part place(int target,long time){return new Part(source,target,time,offset,length,settings);}
        public Part range(long in,long out){
            require(in>=start&&out<=end()&&in<out,"Move the playhead inside the selection");
            return new Part(source,lane,in,sourceAt(in),out-in,settings);
        }
        public Part adjust(Param p,int v){
            require(v>=p.min&&v<=p.max,"Choose "+p.min+" to "+p.max);
            var values=new EnumMap<Param,Integer>(Param.class);
            values.putAll(settings);
            if(v==p.initial)values.remove(p);else values.put(p,v);
            long len=p==Param.SPEED?Math.round(length*value(p)/(double)v):length;
            return new Part(source,lane,start,offset,len,values);
        }
    }
    private static void require(boolean test,String msg){if(!test)throw new IllegalArgumentException(msg);}
    public Cut {
        require(version==1,"Unsupported project version");
        require(List.of(24,30,48,60,120).contains(fps),"Unsupported project FPS");
        tracks=List.copyOf(tracks);parts=List.copyOf(parts);markers=List.copyOf(markers);
        require(tracks.size()==4&&parts.size()<=24&&markers.size()<=128,"Limit of 24 segments and 128 markers");
        for(long t:markers)require(t>=0&&t<=LIMIT,"Invalid marker");
        for(int i=0;i<parts.size();i++){
            var p=parts.get(i);
            for(int j=0;j<i;j++){
                var q=parts.get(j);
                require(p.lane!=q.lane||q.start>=p.end()||p.start>=q.end(),"Track occupied · use a second track");
            }
        }
    }
    public static Cut start(Source source,int fps){
        return new Cut(1,fps,Collections.nCopies(4,new Track(false,false,false,false)),
                List.of(new Part(source,0,0,0,source.duration,Map.of())),List.of());
    }
    public long duration(){return parts.stream().mapToLong(Part::end).max().orElse(0);}
    public long frame(){return SECOND/fps;}
    public long nearest(long time){return Math.clamp(Math.round((double)time/frame())*frame(),0,LIMIT);}
    public long snap(long time,long tolerance,int ignore){
        long best=nearest(time),distance=tolerance+1;
        var candidates=new ArrayList<>(markers);
        for(int i=0;i<parts.size();i++)if(i!=ignore){
            candidates.add(parts.get(i).start);candidates.add(parts.get(i).end());
        }
        for(long t:candidates)if(Math.abs(t-time)<distance){distance=Math.abs(t-time);best=t;}
        return best;
    }
    public Cut mark(long time){
        var all=new TreeSet<>(markers);
        if(!all.add(time))all.remove(time);
        return new Cut(1,fps,tracks,parts,List.copyOf(all));
    }
    public Cut track(int lane,Track t){
        var all=new ArrayList<>(tracks);
        all.set(lane,t);
        return new Cut(1,fps,all,parts,markers);
    }
    private void writable(int lane){require(!tracks.get(lane).locked,"Unlock "+LANES.get(lane)+" first");}
    public Cut replace(int index,Part... changes){
        var all=new ArrayList<>(parts);
        if(index>=0)writable(all.remove(index).lane);
        for(var p:changes)writable(p.lane);
        all.addAll(index<0?all.size():index,List.of(changes));
        return new Cut(1,fps,tracks,all,markers);
    }
    public Cut split(int index,long time){
        var p=parts.get(index);
        return replace(index,p.range(p.start,time),p.range(time,p.end()));
    }
    public Cut join(int index){
        var p=parts.get(index);
        for(int i=0;i<parts.size();i++){
            var q=parts.get(i);
            if(p.lane==q.lane&&p.end()==q.start&&p.source.equals(q.source)&&p.settings.equals(q.settings)
                    &&p.sourceAt(p.end())==q.offset){
                var merged=new Part(p.source,p.lane,p.start,p.offset,p.length+q.length,p.settings);
                return replace(i).replace(index-(i<index?1:0),merged);
            }
        }
        throw new IllegalArgumentException("Join needs two matching adjacent source ranges");
    }
}
