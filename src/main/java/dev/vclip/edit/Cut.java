package dev.vclip.edit;

import dev.vclip.storage.*;
import java.util.*;

/** Timeline time is integral. Every supported frame rate divides the timebase exactly. */
public record Cut(int version, int fps, List<Track> tracks, List<Part> parts, List<Long> markers,MovieExport.Profile output) {
    public Cut(int version,int fps,List<Track> tracks,List<Part> parts,List<Long> markers){
        this(version,fps,tracks,parts,markers,null);
    }
    public Cut delivery(MovieExport.Profile profile){return new Cut(version,fps,tracks,parts,markers,profile);}
    public static final long SECOND=120_000, LIMIT=SECOND*3600;
    public static boolean video(int lane){return lane%4<2;}
    public static String laneName(int lane){return (video(lane)?"V":"A")+(lane/4*2+lane%2+1);}
    public List<String> lanes(boolean audio){
        return java.util.stream.IntStream.range(0,tracks.size()).filter(i->audio||video(i)).mapToObj(Cut::laneName).toList();
    }
    public Cut moreTracks(){
        var all=new ArrayList<>(tracks);
        all.addAll(Collections.nCopies(4,new Track(false,false,false,false)));
        return new Cut(version,fps,all,parts,markers,output);
    }
    public enum Param {
        SPEED(50,200,100), VOLUME(0,300,100), FADE_IN(0,5000,0), FADE_OUT(0,5000,0),
        SCALE(10,200,100), X(-100,100,0), Y(-100,100,0), ROTATE(0,3,0), FLIP_X(0,1,0), FLIP_Y(0,1,0),
        CROP(0,40,0), BRIGHTNESS(-100,100,0), CONTRAST(0,200,100), SATURATION(0,300,100),
        GAMMA(10,300,100), BLUR(0,20,0), SHARPEN(0,5,0), VIGNETTE(0,1,0), NOISE_REDUCTION(0,1,0),
        EXPOSURE(-300,300,0), HUE(-180,180,0), TEMPERATURE(-100,100,0), TINT(-100,100,0),
        SHADOWS(-100,100,0), HIGHLIGHTS(-100,100,0), RED(-100,100,0), GREEN(-100,100,0), BLUE(-100,100,0),
        OPACITY(0,100,100), GRAIN(0,70,0), PIXEL_SIZE(0,64,0), DISTORTION(-100,100,0),
        PAN(-100,100,0), BASS(-15,15,0), MID(-15,15,0), TREBLE(-15,15,0), COMPRESSOR(1,12,1),
        GATE(0,100,0), ECHO(0,80,0);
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
    public enum Curve { Linear, EaseIn, EaseOut }
    /** Points follow the source across trims, splits and speed changes. */
    public record Key(Param param,long tick,int value,Curve curve){
        public Key{
            require((param==Param.X||param==Param.Y||param==Param.VOLUME)&&tick>=0&&curve!=null
                    &&value>=param.min&&value<=param.max,"Invalid animation point");
        }
    }
    public record Part(Source source,int lane,long start,long offset,long length,Map<Param,Integer> settings,List<Key> keys) {
        public Part(Source source,int lane,long start,long offset,long length,Map<Param,Integer> settings){
            this(source,lane,start,offset,length,settings,List.of());
        }
        public Part {
            if(keys==null)keys=List.of(); // Projects written before animation support.
            require(keys.size()<=16,"Maximum 16 animation points per segment");
            keys=keys.stream().sorted(Comparator.comparing(Key::param).thenComparingLong(Key::tick)).toList();
            Key previous=null;
            for(var key:keys){
                require(key.tick<=source.duration&&(previous==null||key.param!=previous.param||key.tick!=previous.tick),
                    "Invalid or duplicate point");
                previous=key;
            }
            settings=Map.copyOf(settings);
            settings.forEach((p,v)->require(v>=p.min&&v<=p.max,"Invalid "+p));
            int speed=settings.getOrDefault(Param.SPEED,100);
            require(lane>=0&&lane<32&&start>=0&&start<LIMIT&&length>0&&length<=LIMIT-start
                &&offset>=0&&offset<source.duration&&offset+Math.round(length*speed/100.)<=source.duration+1,
                "Outside media or timeline");
            require(video(lane)||source.audio,"Source has no audio");
        }
        public Part key(Param param,long time,Integer value,Curve curve){
            require(start<=time&&time<end(),"Place playhead inside selected clip");
            long tick=sourceAt(time);
            var points=new ArrayList<>(keys);
            boolean removed=points.removeIf(k->k.param==param&&k.tick==tick);
            if(value!=null)points.add(new Key(param,tick,value,curve));
            else require(removed,"No point at this frame");
            return new Part(source,lane,start,offset,length,settings,points);
        }
        public Part clear(Param param){
            return new Part(source,lane,start,offset,length,settings,keys.stream().filter(k->k.param!=param).toList());
        }
        public long timeline(Key k){return start+Math.round((k.tick-offset)*100./value(Param.SPEED));}
        public long end(){return start+length;}
        public int value(Param p){return settings.getOrDefault(p,p.initial);}
        public long sourceAt(long time){return offset+Math.round((time-start)*value(Param.SPEED)/100.);}
        public Part place(int target,long time){return new Part(source,target,time,offset,length,settings,keys);}
        public Part range(long in,long out){
            require(in>=start&&out<=end()&&in<out,"Move the playhead inside the selection");
            return new Part(source,lane,in,sourceAt(in),out-in,settings,keys);
        }
        public Part adjust(Param p,int v){
            require(v>=p.min&&v<=p.max,"Choose "+p.min+" to "+p.max);
            var values=new EnumMap<Param,Integer>(Param.class);
            values.putAll(settings);
            if(v==p.initial)values.remove(p);else values.put(p,v);
            long len=p==Param.SPEED?Math.round(length*value(p)/(double)v):length;
            return new Part(source,lane,start,offset,len,values,keys);
        }
    }
    private static void require(boolean test,String msg){if(!test)throw new IllegalArgumentException(msg);}
    public Cut {
        if(output==null)output=new MovieExport.Profile(1280,720,fps,10,192,true);
        require(version==1,"Unsupported project version");
        require(List.of(24,30,48,60,120).contains(fps),"Unsupported project FPS");
        tracks=List.copyOf(tracks);parts=List.copyOf(parts);markers=List.copyOf(markers);
        require(tracks.size()>=4&&tracks.size()<=32&&tracks.size()%4==0&&parts.size()<=256&&markers.size()<=128,"Limit of 32 tracks, 256 segments and 128 markers");
        for(long t:markers)require(t>=0&&t<=LIMIT,"Invalid marker");
        for(int i=0;i<parts.size();i++){
            var p=parts.get(i);
            require(p.lane<tracks.size(),"Missing track");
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
        return new Cut(1,fps,tracks,parts,List.copyOf(all),output);
    }
    public Cut track(int lane,Track t){
        var all=new ArrayList<>(tracks);
        all.set(lane,t);
        return new Cut(1,fps,all,parts,markers,output);
    }
    private void writable(int lane){require(!tracks.get(lane).locked,"Unlock "+laneName(lane)+" first");}
    public Cut replace(int index,Part... changes){
        var all=new ArrayList<>(parts);
        if(index>=0)writable(all.remove(index).lane);
        for(var p:changes)writable(p.lane);
        all.addAll(index<0?all.size():index,List.of(changes));
        return new Cut(1,fps,tracks,all,markers,output);
    }
    public Cut split(int index,long time){
        var p=parts.get(index);
        return replace(index,p.range(p.start,time),p.range(time,p.end()));
    }
    public Cut ripple(int index){
        var p=parts.get(index);
        writable(p.lane);
        var all=new ArrayList<Part>();
        for(var q:parts)if(q!=p)all.add(q.lane==p.lane&&q.start>=p.end()?q.place(q.lane,q.start-p.length):q);
        return new Cut(version,fps,tracks,all,markers,output);
    }
    private int neighbor(Part p,boolean next){
        for(int j=0;j<parts.size();j++){
            var q=parts.get(j);
            if(q.lane==p.lane&&(next?q.start==p.end():q.end()==p.start))return j;
        }
        throw new IllegalArgumentException("This edit needs adjacent clips on the same track");
    }
    // Shift the source in-point at the segment's playback rate, including extensions.
    private static Part span(Part p,long start,long end){
        return new Part(p.source,p.lane,start,p.sourceAt(start),end-start,p.settings,p.keys);
    }
    public enum Tool { Slip, Roll, Slide, ExtendStart, ExtendEnd }
    public Cut precision(int index,Tool tool,long frames){
        var p=parts.get(index);
        writable(p.lane);
        require(Math.abs(frames)<=LIMIT/frame()&&frames!=Long.MIN_VALUE,"Invalid frame displacement");
        long delta=frames*frame();
        var all=new ArrayList<>(parts);
        switch(tool){
            case Slip->all.set(index,new Part(p.source,p.lane,p.start,p.sourceAt(p.start+delta),p.length,p.settings,p.keys));
            case ExtendStart->all.set(index,span(p,p.start+delta,p.end()));
            case ExtendEnd->all.set(index,span(p,p.start,p.end()+delta));
            case Roll,Slide->{
                int right=neighbor(p,true);
                var q=parts.get(right);
                all.set(right,span(q,q.start+delta,q.end()));
                if(tool==Tool.Roll)all.set(index,span(p,p.start,p.end()+delta));
                else{
                    int left=neighbor(p,false);
                    var r=parts.get(left);
                    all.set(left,span(r,r.start,r.end()+delta));
                    all.set(index,p.place(p.lane,p.start+delta));
                }
            }
        }
        return new Cut(version,fps,tracks,all,markers,output);
    }
    public Cut join(int index){
        var p=parts.get(index);
        for(int i=0;i<parts.size();i++){
            var q=parts.get(i);
            if(p.lane==q.lane&&p.end()==q.start&&p.source.equals(q.source)&&p.settings.equals(q.settings)&&p.keys.equals(q.keys)
                    &&p.sourceAt(p.end())==q.offset){
                var merged=new Part(p.source,p.lane,p.start,p.offset,p.length+q.length,p.settings,p.keys);
                return replace(i).replace(index-(i<index?1:0),merged);
            }
        }
        throw new IllegalArgumentException("Join needs two matching adjacent source ranges");
    }
}
