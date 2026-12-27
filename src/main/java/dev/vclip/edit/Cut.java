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
        GATE(0,100,0), ECHO(0,80,0),
        LIFT(-100,100,0), GAIN(0,300,100), OFFSET(-100,100,0), PIVOT(0,100,50),
        BLACKS(-100,100,0), WHITES(-100,100,0),
        RED_LOW(0,100,25), RED_MID(0,100,50), RED_HIGH(0,100,75),
        GREEN_LOW(0,100,25), GREEN_MID(0,100,50), GREEN_HIGH(0,100,75),
        BLUE_LOW(0,100,25), BLUE_MID(0,100,50), BLUE_HIGH(0,100,75),
        RED_HUE(-180,180,0), YELLOW_HUE(-180,180,0), GREEN_HUE(-180,180,0),
        CYAN_HUE(-180,180,0), BLUE_HUE(-180,180,0), MAGENTA_HUE(-180,180,0),
        RED_SAT(-100,100,0), YELLOW_SAT(-100,100,0), GREEN_SAT(-100,100,0),
        CYAN_SAT(-100,100,0), BLUE_SAT(-100,100,0), MAGENTA_SAT(-100,100,0),
        LOW_ANGLE(0,359,0), LOW_AMOUNT(0,100,0), MID_ANGLE(0,359,0), MID_AMOUNT(0,100,0),
        HIGH_ANGLE(0,359,0), HIGH_AMOUNT(0,100,0),
        MASK(0,4,0), MASK_X(-100,100,0), MASK_Y(-100,100,0), MASK_W(1,200,70), MASK_H(1,200,70),
        FEATHER(0,100,0), EXPAND(-100,100,0), INVERT(0,1,0), ANGLE(-180,180,0),
        TOP_LEFT(0,100,15), TOP_RIGHT(0,100,85), LOWER_LEFT(0,100,0), LOWER_RIGHT(0,100,100),
        KEY_RGB(0,0xffffff,0x00ff00), KEY_RANGE(0,100,0), KEY_SOFT(0,100,8),
        BLEND(0,2,0), BACKDROP(0,30,0), GLOW(0,100,0), RGB_SHIFT(0,32,0),
        NOISE(0,70,0), TRAILS(1,6,1), SHAKE(0,15,0), ENTRANCE(0,5,0), EXIT(0,5,0);
        public final int min,max,initial;
        Param(int a,int b,int c){min=a;max=b;initial=c;}
    }
    public record Track(boolean locked,boolean hidden,boolean mute,boolean solo,int group) {
        public Track(boolean locked,boolean hidden,boolean mute,boolean solo){this(locked,hidden,mute,solo,0);}
        public Track {require(group>=0&&group<=32,"Invalid track group");}
        Track link(int id){return new Track(locked,hidden,mute,solo,id);}
    }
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
            require((param==Param.X||param==Param.Y||param==Param.VOLUME||param==Param.OPACITY||
                    param==Param.MASK_X||param==Param.MASK_Y||param==Param.MASK_W||param==Param.MASK_H)&&tick>=0&&curve!=null
                    &&value>=param.min&&value<=param.max,"Invalid animation point");
        }
    }
    public record Part(Source source,int lane,long start,long offset,long length,Map<Param,Integer> settings,List<Key> keys,int group,Luts.Look look) {
        public Part(Source source,int lane,long start,long offset,long length,Map<Param,Integer> settings,List<Key> keys,int group){
            this(source,lane,start,offset,length,settings,keys,group,null);
        }
        public Part withLook(Luts.Look next){return new Part(source,lane,start,offset,length,settings,keys,group,next);}
        public Part(Source source,int lane,long start,long offset,long length,Map<Param,Integer> settings,List<Key> keys){
            this(source,lane,start,offset,length,settings,keys,0);
        }
        public Part link(int id){return new Part(source,lane,start,offset,length,settings,keys,id,look);}
        public Part(Source source,int lane,long start,long offset,long length,Map<Param,Integer> settings){
            this(source,lane,start,offset,length,settings,List.of());
        }
        public Part {
            require(group>=0&&group<=256,"Invalid clip group");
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
            return new Part(source,lane,start,offset,length,settings,points,group,look);
        }
        public Part clear(Param param){
            return new Part(source,lane,start,offset,length,settings,keys.stream().filter(k->k.param!=param).toList(),group,look);
        }
        public long timeline(Key k){return start+Math.round((k.tick-offset)*100./value(Param.SPEED));}
        public long end(){return start+length;}
        public int value(Param p){return settings.getOrDefault(p,p.initial);}
        public long sourceAt(long time){return offset+Math.round((time-start)*value(Param.SPEED)/100.);}
        public Part place(int target,long time){return new Part(source,target,time,offset,length,settings,keys,group,look);}
        public Part range(long in,long out){
            require(in>=start&&out<=end()&&in<out,"Move the playhead inside the selection");
            return new Part(source,lane,in,sourceAt(in),out-in,settings,keys,group,look);
        }
        public Part adjust(Param p,int v){
            require(v>=p.min&&v<=p.max,"Choose "+p.min+" to "+p.max);
            var values=new EnumMap<Param,Integer>(Param.class);
            values.putAll(settings);
            if(v==p.initial)values.remove(p);else values.put(p,v);
            long len=p==Param.SPEED?Math.round(length*value(p)/(double)v):length;
            return new Part(source,lane,start,offset,len,values,keys,group,look);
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
        return snap(time,tolerance,Set.of(ignore));
    }
    public long snap(long time,long tolerance,Set<Integer> ignore){
        long best=nearest(time),distance=tolerance+1;
        var candidates=new ArrayList<>(markers);
        for(int i=0;i<parts.size();i++)if(!ignore.contains(i)){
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
        var base=tracks.get(lane);
        for(int i=0;i<tracks.size();i++){
            var r=tracks.get(i);
            if(i!=lane&&(base.group==0||r.group!=base.group))continue;
            all.set(i,new Track(base.locked!=t.locked?t.locked:r.locked,
                video(i)&&base.hidden!=t.hidden?t.hidden:r.hidden,
                base.mute!=t.mute?t.mute:r.mute,base.solo!=t.solo?t.solo:r.solo,r.group));
        }
        return new Cut(version,fps,all,parts,markers,output);
    }
    /** Join another track's group, or pass -1 to unlink only this track. */
    public Cut trackGroup(int lane,int target){
        require(lane>=0&&lane<tracks.size()&&target>=-1&&target<tracks.size()&&target!=lane,"Choose a different track");
        var all=new ArrayList<>(tracks);
        int id=target<0?0:tracks.get(target).group;
        if(target>=0&&id==0){
            var used=new BitSet();
            tracks.forEach(t->used.set(t.group));
            id=used.nextClearBit(1);
            all.set(target,tracks.get(target).link(id));
        }
        all.set(lane,tracks.get(lane).link(id));
        return new Cut(version,fps,all,parts,markers,output);
    }
    public Set<Integer> members(int index){
        int group=parts.get(index).group;
        if(group==0)return Set.of(index);
        var members=new LinkedHashSet<Integer>();
        for(int i=0;i<parts.size();i++)if(parts.get(i).group==group)members.add(i);
        return members;
    }
    private Cut edit(Set<Integer> indices,java.util.function.UnaryOperator<Part> change){
        require(!indices.isEmpty(),"Select clips first");
        var all=new ArrayList<>(parts);
        for(int i:indices){
            var p=parts.get(i);
            writable(p.lane);
            var next=change.apply(p);
            if(next!=null){
                require(next.lane<tracks.size(),"Outside available tracks");
                writable(next.lane);
            }
            all.set(i,next);
        }
        all.removeIf(Objects::isNull);
        return new Cut(version,fps,tracks,all,markers,output);
    }
    public Cut link(Set<Integer> indices,boolean together){
        require(!together||indices.size()>1,"Select at least two clips");
        var used=new BitSet();
        parts.forEach(p->used.set(p.group));
        int id=together?used.nextClearBit(1):0;
        return edit(indices,p->p.link(id));
    }
    public Cut move(Set<Integer> indices,long delta,int lanes){
        return edit(indices,p->p.place(p.lane+lanes,p.start+delta));
    }
    public Cut remove(Set<Integer> indices){
        return edit(indices,p->null);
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
        return new Part(p.source,p.lane,start,p.sourceAt(start),end-start,p.settings,p.keys,p.group,p.look);
    }
    public enum Tool { Slip, Roll, Slide, ExtendStart, ExtendEnd }
    public Cut precision(int index,Tool tool,long frames){
        var p=parts.get(index);
        writable(p.lane);
        require(Math.abs(frames)<=LIMIT/frame()&&frames!=Long.MIN_VALUE,"Invalid frame displacement");
        long delta=frames*frame();
        var all=new ArrayList<>(parts);
        switch(tool){
            case Slip->all.set(index,new Part(p.source,p.lane,p.start,p.sourceAt(p.start+delta),p.length,p.settings,p.keys,p.group,p.look));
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
            if(p.lane==q.lane&&p.end()==q.start&&p.source.equals(q.source)&&p.settings.equals(q.settings)&&Objects.equals(p.look,q.look)&&p.group==q.group&&p.keys.equals(q.keys)
                    &&p.sourceAt(p.end())==q.offset){
                var merged=new Part(p.source,p.lane,p.start,p.offset,p.length+q.length,p.settings,p.keys,p.group,p.look);
                return replace(i).replace(index-(i<index?1:0),merged);
            }
        }
        throw new IllegalArgumentException("Join needs two matching adjacent source ranges");
    }
}
