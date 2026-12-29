package dev.vclip.edit;

import dev.vclip.storage.*;
import java.util.*;

/** Timeline time is integral. Every supported frame rate divides the timebase exactly. */
public record Cut(int version, int fps, List<Track> tracks, List<Part> parts, List<Long> markers,MovieExport.Profile output,int masterDb) {
    public Cut(int version,int fps,List<Track> tracks,List<Part> parts,List<Long> markers,MovieExport.Profile output){
        this(version,fps,tracks,parts,markers,output,0);
    }
    public Cut master(int db){return new Cut(version,fps,tracks,parts,markers,output,db);}
    public Cut strip(int lane,int db,int pan,boolean bypass){
        var list=new ArrayList<>(tracks);
        var t=list.get(lane);
        require(!t.locked,"Unlock the track before mixing");
        list.set(lane,new Track(t.locked,t.hidden,t.mute,t.solo,t.group,db,pan,bypass));
        return new Cut(version,fps,list,parts,markers,output,masterDb);
    }
    public Cut(int version,int fps,List<Track> tracks,List<Part> parts,List<Long> markers){
        this(version,fps,tracks,parts,markers,null);
    }
    public Cut delivery(MovieExport.Profile profile){return new Cut(version,fps,tracks,parts,markers,profile,masterDb);}
    public static final long SECOND=120_000, LIMIT=SECOND*3600;
    public static boolean video(int lane){return lane%4<2;}
    public static String laneName(int lane){return (video(lane)?"V":"A")+(lane/4*2+lane%2+1);}
    public List<String> lanes(boolean audio){
        return java.util.stream.IntStream.range(0,tracks.size()).filter(i->audio||video(i)).mapToObj(Cut::laneName).toList();
    }
    public Cut moreTracks(){
        var all=new ArrayList<>(tracks);
        all.addAll(Collections.nCopies(4,new Track(false,false,false,false)));
        return new Cut(version,fps,all,parts,markers,output,masterDb);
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
        NOISE(0,70,0), TRAILS(1,6,1), SHAKE(0,15,0), ENTRANCE(0,5,0), EXIT(0,5,0), HOLD(0,1,0), ROTATION(-360,360,0), REVERSE(0,1,0), INTERPOLATION(0,2,0),
        MASK_B(0,4,0), B_X(-100,100,0), B_Y(-100,100,0), B_W(1,200,70), B_H(1,200,70),
        B_FEATHER(0,100,0), B_EXPAND(-100,100,0), B_INVERT(0,1,0), B_ANGLE(-180,180,0),
        B_TOP_LEFT(0,100,15), B_TOP_RIGHT(0,100,85), B_LOWER_LEFT(0,100,0), B_LOWER_RIGHT(0,100,100),
        MASK_MIX(0,2,0);
        public final int min,max,initial;
        Param(int a,int b,int c){min=a;max=b;initial=c;}
    }
    public record Track(boolean locked,boolean hidden,boolean mute,boolean solo,int group,int db,int pan,boolean bypass) {
        public Track(boolean locked,boolean hidden,boolean mute,boolean solo,int group){
            this(locked,hidden,mute,solo,group,0,0,false);
        }
        public Track(boolean locked,boolean hidden,boolean mute,boolean solo){this(locked,hidden,mute,solo,0);}
        public Track {require(db>=-60&&db<=12&&pan>=-100&&pan<=100,"Invalid channel level");require(group>=0&&group<=32,"Invalid track group");}
        Track link(int id){return new Track(locked,hidden,mute,solo,id,db,pan,bypass);}
    }
    public record Source(String path,long modified,long bytes,long duration,boolean audio,Title title) {
        public Source(String path,long modified,long bytes,long duration,boolean audio){
            this(path,modified,bytes,duration,audio,null);
        }
        public Source {
            require(title==null||("Title.png".equals(path)&&!audio&&modified==0&&bytes==1&&duration==LIMIT),
                    "Invalid generated title");
            require(path!=null&&path.length()<=4096&&duration>0&&duration<=LIMIT&&bytes>0,"Invalid source");
        }
        public static Source from(Storage.Entry e,MediaInfo info){
            require(info!=null&&info.width()>0&&info.height()>0&&(long)info.width()*info.height()<=16777216,
                    "Unsupported source dimensions");
            return new Source(e.path().toString(),e.modified(),e.bytes(),Catalog.still(e.path())?5*SECOND:Math.round(info.duration()*SECOND),info.audio());
        }
    }
    public enum Curve { Linear, EaseIn, EaseOut, Bezier }
    /** Points follow the source across trims, splits and speed changes. */
    public record Key(Param param,long tick,int value,Curve curve,int first,int second){
        public Key(Param param,long tick,int value,Curve curve){
            this(param,tick,value,curve,0,curve==Curve.Bezier?100:0);
        }
        public Key{
            require(first>=0&&first<=100&&second>=0&&second<=100,"Control heights must be between 0 and 100");
            require((param==Param.SPEED||param==Param.X||param==Param.Y||param==Param.VOLUME||param==Param.OPACITY||
                    param==Param.SCALE||param==Param.ROTATION||param==Param.SHAKE||
                    param==Param.BRIGHTNESS||param==Param.SATURATION||
                    param==Param.MASK_X||param==Param.MASK_Y||param==Param.MASK_W||param==Param.MASK_H||
                    param==Param.B_X||param==Param.B_Y||param==Param.B_W||param==Param.B_H)&&tick>=0&&curve!=null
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
            require(group>=0,"Invalid clip group");
            if(keys==null)keys=List.of(); // Projects written before animation support.
            require(keys.size()<=64,"Maximum 64 animation points per segment");
            keys=keys.stream().sorted(Comparator.comparing(Key::param).thenComparingLong(Key::tick)).toList();
            Key previous=null;
            int channel=0;
            for(var key:keys){
                channel=previous!=null&&previous.param==key.param?channel+1:1;
                require(channel<=(key.param==Param.SPEED?10:16),"Maximum 10 speed points or 16 per other channel");
                require(key.tick<=source.duration&&(previous==null||key.param!=previous.param||key.tick!=previous.tick),
                    "Invalid or duplicate point");
                previous=key;
            }
            settings=Map.copyOf(settings);
            settings.forEach((p,v)->require(v>=p.min&&v<=p.max,"Invalid "+p));
            int speed=settings.getOrDefault(Param.SPEED,100);
            boolean hold=settings.getOrDefault(Param.HOLD,0)==1;
            require(settings.getOrDefault(Param.REVERSE,0)==0||(!hold&&!Catalog.still(java.nio.file.Path.of(source.path))),
                    "Only moving footage can play backward");
            require(!hold||(video(lane)&&!TimeMap.ramp(keys)&&speed==100),"Freeze frames are silent video only");
            require(lane>=0&&lane<32&&start>=0&&start<LIMIT&&length>0&&length<=LIMIT-start
                &&offset>=0&&offset<source.duration&&(hold||TimeMap.source(keys,speed,offset,length)<=source.duration+1),
                "Outside media or timeline");
            require(SoundFiles.format(source.path).isEmpty()||(!video(lane)&&source.audio),"Choose an audio lane for this file");
            require(video(lane)||source.audio,"Source has no audio");
        }
        public boolean ramped(){return TimeMap.ramp(keys);}
        public boolean held(){return value(Param.HOLD)!=0;}
        // sourceAt() follows a monotonically increasing edit clock, including
        // on a reverse clip. Mirror the interval only when reading actual media.
        public boolean reversed(){return value(Param.REVERSE)==1;}
        public long footageAt(long time){
            long tick=Math.clamp(sourceAt(time),0,source.duration);
            return reversed()?source.duration-tick:tick;
        }
        public Part reverse(){
            require(!held(),"A frame hold cannot run backward");
            long next=source.duration-sourceEnd(),shift=next-offset;
            var values=new EnumMap<Param,Integer>(Param.class);
            values.putAll(settings);
            if(reversed())values.remove(Param.REVERSE);else values.put(Param.REVERSE,1);
            // Keep the existing animation and speed curves in timeline order.
            var moved=new ArrayList<Key>();
            for(var k:keys){
                long at=k.tick+shift;
                require(at>=0&&at<=source.duration,"An off-clip point would be lost · undo the trim or remove that point first");
                moved.add(new Key(k.param,at,k.value,k.curve,k.first,k.second));
            }
            return new Part(source,lane,start,next,length,values,moved,group,look);
        }
        public long sourceEnd(){return Math.min(source.duration,sourceAt(end()));}
        private Part points(List<Key> next){
            var ordered=next.stream().sorted(Comparator.comparing(Key::param).thenComparingLong(Key::tick)).toList();
            // Keep the exact trimmed duration when only a visual/audio point changes.
            boolean retimed=!keys.stream().takeWhile(k->k.param==Param.SPEED).toList()
                    .equals(ordered.stream().takeWhile(k->k.param==Param.SPEED).toList());
            long duration=retimed?
                    TimeMap.length(ordered,value(Param.SPEED),offset,sourceEnd()):length;
            return new Part(source,lane,start,offset,duration,settings,ordered,group,look);
        }
        public Part key(Param param,long time,Integer value,Curve curve){
            return key(param,time,value,curve,0,curve==Curve.Bezier?100:0);
        }
        public Part key(Param param,long time,Integer value,Curve curve,int first,int second){
            require(start<=time&&time<=end()&&!held(),"Place playhead on a moving clip");
            long tick=Math.min(source.duration,sourceAt(time));
            var points=new ArrayList<>(keys);
            boolean removed=points.removeIf(k->k.param==param&&k.tick==tick);
            if(value!=null)points.add(new Key(param,tick,value,curve,first,second));
            else require(removed,"No point at this frame");
            return points(points);
        }
        public Part transfer(Key point,long target,boolean copy){
            require(keys.contains(point)&&target>=start&&target<=end(),"Place playhead on the selected clip");
            long tick=Math.min(source.duration,sourceAt(target));
            require(keys.stream().noneMatch(k->k.param==point.param&&k.tick==tick),"Point already exists at destination");
            var next=new ArrayList<>(keys);
            if(!copy)next.remove(point);
            next.add(new Key(point.param,tick,point.value,point.curve,point.first,point.second));
            return points(next);
        }
        public Part remove(Key point){
            require(keys.contains(point),"Select an existing point");
            return points(keys.stream().filter(k->!point.equals(k)).toList());
        }
        public Part clear(Param param){
            return points(keys.stream().filter(k->k.param!=param).toList());
        }
        public Part ramp(int... speeds){
            require(!held()&&speeds.length>=2&&speeds.length<=10,"Select a moving clip");
            var points=new ArrayList<>(keys);
            points.removeIf(k->k.param==Param.SPEED);
            for(int i=0;i<speeds.length;i++)
                points.add(new Key(Param.SPEED,offset+(sourceEnd()-offset)*i/(speeds.length-1),speeds[i],Curve.Bezier));
            return points(points);
        }
        public long timeline(Key k){return start+TimeMap.length(keys,value(Param.SPEED),offset,k.tick);}
        public long end(){return start+length;}
        public int value(Param p){return settings.getOrDefault(p,p.initial);}
        public long sourceAt(long time){return held()?offset:TimeMap.source(keys,value(Param.SPEED),offset,time-start);}
        public int sample(Param param,long time){return (int)Math.round(sampleValue(param,time));}
        public double sampleValue(Param param,long time){
            Key left=null;
            for(var k:keys)if(k.param==param){
                if(timeline(k)>=time){
                    if(left==null)return k.value;
                    double u=(time-timeline(left))/(double)Math.max(1,timeline(k)-timeline(left));
                    if(param==Param.SPEED)u=(sourceAt(time)-left.tick)/(double)(k.tick-left.tick);
                    double t=u*(TimeMap.a(left)+u*(TimeMap.b(left)+u*TimeMap.c(left)));
                    if(param==Param.SPEED)return 100/(TimeMap.stretch(left)*(1-t)+TimeMap.stretch(k)*t);
                    return left.value+(k.value-left.value)*t;
                }
                left=k;
            }
            return left==null?value(param):left.value;
        }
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
            require(p!=Param.HOLD,"Use Freeze frame");
            require(p!=Param.REVERSE,"Use reverse playback");
            require(p!=Param.SPEED||(!held()&&!ramped()),"Clear the speed curve before setting constant speed");
            long len=p==Param.SPEED?Math.round((sourceEnd()-offset)*100./v):length;
            return new Part(source,lane,start,offset,len,values,keys,group,look);
        }
    }
    private static void require(boolean test,String msg){if(!test)throw new IllegalArgumentException(msg);}
    public Cut {
        require(masterDb>=-60&&masterDb<=12,"Invalid master volume");
        if(output==null)output=new MovieExport.Profile(1280,720,fps,10,192,true);
        require(version==1,"Unsupported project version");
        require(List.of(24,30,48,60,120).contains(fps),"Unsupported project FPS");
        tracks=List.copyOf(tracks);parts=List.copyOf(parts);markers=List.copyOf(markers);
        require(tracks.size()>=4&&tracks.size()<=32&&tracks.size()%4==0&&markers.size()<=128,"Limit of 32 tracks and 128 markers");
        for(long t:markers)require(t>=0&&t<=LIMIT,"Invalid marker");
        // Never reorder the persisted list. Editor selection refers to its indices.
        var ordered=parts.toArray(Part[]::new);
        Arrays.sort(ordered,Comparator.comparingLong(Part::start));
        long[] ends=new long[tracks.size()];
        for(var p:ordered){
            require(p.lane<tracks.size(),"Missing track");
            require(ends[p.lane]<=p.start,"Track occupied · use a second track");
            ends[p.lane]=p.end();
        }
    }
    public static Cut start(Source source,int fps){
        return new Cut(1,fps,Collections.nCopies(4,new Track(false,false,false,false)),
                List.of(new Part(source,SoundFiles.format(source.path).isEmpty()?0:2,0,0,source.duration,Map.of())),List.of());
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
        return new Cut(1,fps,tracks,parts,List.copyOf(all),output,masterDb);
    }
    public Cut track(int lane,Track t){
        var all=new ArrayList<>(tracks);
        var base=tracks.get(lane);
        for(int i=0;i<tracks.size();i++){
            var r=tracks.get(i);
            if(i!=lane&&(base.group==0||r.group!=base.group))continue;
            all.set(i,new Track(base.locked!=t.locked?t.locked:r.locked,
                video(i)&&base.hidden!=t.hidden?t.hidden:r.hidden,
                base.mute!=t.mute?t.mute:r.mute,base.solo!=t.solo?t.solo:r.solo,r.group,r.db,r.pan,r.bypass));
        }
        return new Cut(version,fps,all,parts,markers,output,masterDb);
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
        return new Cut(version,fps,all,parts,markers,output,masterDb);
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
        return new Cut(version,fps,tracks,all,markers,output,masterDb);
    }
    public Cut link(Set<Integer> indices,boolean together){
        require(!together||indices.size()>1,"Select at least two clips");
        var used=new HashSet<Integer>();
        parts.forEach(p->used.add(p.group));
        int available=1;
        while(used.contains(available))available++;
        int id=together?available:0;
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
        return new Cut(1,fps,tracks,all,markers,output,masterDb);
    }
    public Cut split(int index,long time){
        var p=parts.get(index);
        return replace(index,p.range(p.start,time),p.range(time,p.end()));
    }
    /** Replace only the selected time range. The surrounding source and
     * subsequent edits stay in sync even when the original clip has a ramp. */
    public Cut freeze(int index,long tick,long duration){
        var p=parts.get(index);
        require(video(p.lane)&&!p.held()&&tick>=p.start&&tick<p.end()&&duration>0&&duration<=p.end()-tick,
                "Freeze must fit inside a video clip");
        var next=new ArrayList<Part>();
        if(tick>p.start)next.add(p.range(p.start,tick));
        var settings=new EnumMap<Param,Integer>(Param.class);
        settings.putAll(p.settings);
        settings.remove(Param.SPEED);
        settings.put(Param.HOLD,1);
        for(var point:p.keys)if(point.param!=Param.SPEED)
            settings.put(point.param,p.sample(point.param,tick));
        settings.remove(Param.REVERSE);
        long frameAt=p.reversed()?Math.max(0,p.footageAt(tick)-frame()):p.sourceAt(tick);
        next.add(new Part(p.source,p.lane,tick,frameAt,duration,settings,List.of(),p.group,p.look));
        if(tick+duration<p.end())next.add(p.range(tick+duration,p.end()));
        return replace(index,next.toArray(Part[]::new));
    }
    public Cut ripple(int index){
        var p=parts.get(index);
        writable(p.lane);
        var all=new ArrayList<Part>();
        for(var q:parts)if(q!=p)all.add(q.lane==p.lane&&q.start>=p.end()?q.place(q.lane,q.start-p.length):q);
        return new Cut(version,fps,tracks,all,markers,output,masterDb);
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
        return new Cut(version,fps,tracks,all,markers,output,masterDb);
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
