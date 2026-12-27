package dev.vclip.edit;

import java.util.*;
import static dev.vclip.edit.Cut.*;
import static dev.vclip.edit.Cut.Param.SPEED;
import static dev.vclip.edit.Composition.seconds;

/** Speed points are attached to source ticks. Interpolate stretch (seconds of
 * output per second of source), then integrate it. The result stays strictly
 * increasing even on a curve that accelerates and slows again. */
final class TimeMap {
    private TimeMap(){}
    static boolean ramp(List<Key> keys){
        // Part sorts by Param and SPEED is the first enum constant.
        return !keys.isEmpty()&&keys.getFirst().param()==SPEED;
    }
    static double stretch(Key point){return 100./point.value();}
    static double a(Key k){return switch(k.curve()){
        case Linear->1;case EaseIn->0;case EaseOut->2;case Bezier->.03*k.first();
    };}
    static double b(Key k){return switch(k.curve()){
        case Linear->0;case EaseIn->1;case EaseOut->-1;case Bezier->.03*(k.second()-2*k.first());
    };}
    static double c(Key k){return k.curve()==Curve.Bezier?1+.03*(k.first()-k.second()):0;}
    static double integral(Key k,double u){
        return u*u*(a(k)/2+u*(b(k)/3+u*c(k)/4));
    }
    static double clock(List<Key> keys,int speed,double tick){
        if(!ramp(keys))return tick*100./speed;
        Key left=keys.getFirst();
        if(tick<=left.tick())return tick*stretch(left);
        double t=left.tick()*stretch(left);
        for(int i=1;i<keys.size()&&keys.get(i).param()==SPEED;i++){
            var right=keys.get(i);
            long width=right.tick()-left.tick();
            double u=Math.min(1,(tick-left.tick())/width);
            t+=width*(stretch(left)*u+(stretch(right)-stretch(left))*integral(left,u));
            if(tick<=right.tick())return t;
            left=right;
        }
        return t+(tick-left.tick())*stretch(left);
    }
    static long length(List<Key> keys,int speed,long start,long end){
        return Math.round(clock(keys,speed,end)-clock(keys,speed,start));
    }
    static long source(List<Key> keys,int speed,long offset,long elapsed){
        if(elapsed==0)return offset;
        if(!ramp(keys))return offset+Math.round(elapsed*speed/100.);
        double target=clock(keys,speed,offset)+elapsed;
        // Stretch is bounded to 0.5 .. 2. Keep out-of-range edits out of
        // range so the Part constructor can reject them, never clamp silently.
        double lo=offset+Math.min(2.*elapsed,.5*elapsed),hi=offset+Math.max(2.*elapsed,.5*elapsed);
        while(hi-lo>.001){
            double mid=(lo+hi)/2;
            if(clock(keys,speed,mid)<target)lo=mid;else hi=mid;
        }
        return Math.round((lo+hi)/2);
    }
    static String num(double x){return String.format(Locale.ROOT,"%.10f",x);}
    static String shape(Key key,String u){
        return switch(key.curve()){
            case Linear->u;
            case EaseIn->"pow("+u+",2)";
            case EaseOut->"(1-pow(1-"+u+",2))";
            case Bezier->"("+u+"*("+num(a(key))+"+"+u+"*("+num(b(key))+"+"+u+"*"+num(c(key))+")))";
        };
    }
    // Use the same polynomial in FFmpeg as in source(). Subtract the exact
    // clock at the seek point rather than starting a fresh ramp on every seek.
    static String video(Part p,long in){
        var keys=p.keys();
        if(!ramp(keys))return "setpts=(PTS-STARTPTS)/"+Composition.factor(p,SPEED);
        var left=keys.getFirst();
        double zero=clock(keys,100,in);
        StringBuilder formula=new StringBuilder("settb=AVTB,setpts='(st(0,(PTS-STARTPTS)*TB+"+seconds(in)+");");
        int depth=0;
        for(int i=1;i<keys.size()&&keys.get(i).param()==SPEED;i++){
            var right=keys.get(i);
            if(in<right.tick()){
                if(depth==0&&in<left.tick()){
                    formula.append("if(lt(ld(0),"+seconds(left.tick())+"),(ld(0)-"+seconds(in)+")*"+num(stretch(left))+",");
                    depth++;
                }
                String width=seconds(right.tick()-left.tick());
                formula.append("if(lt(ld(0),"+seconds(right.tick())+"),(st(1,(ld(0)-"+seconds(left.tick())+")/"+width+");"+
                    num((clock(keys,100,left.tick())-zero)/SECOND)+"+"+width+"*ld(1)*("+num(stretch(left))+
                    "+("+num(stretch(right)-stretch(left))+")*ld(1)*("+num(a(left)/2)+"+ld(1)*("+num(b(left)/3)+
                    "+ld(1)*"+num(c(left)/4)+")))),");
                depth++;
            }
            left=right;
        }
        if(depth==0)return "settb=AVTB,setpts=(PTS-STARTPTS)*"+num(stretch(in<left.tick()?keys.getFirst():left));
        return formula+num((clock(keys,100,left.tick())-zero)/SECOND)+"+(ld(0)-"+seconds(left.tick())+")*"+
                num(stretch(left))+")".repeat(depth)+")/TB'";
    }
    /** Pitch-preserving tempo automation. Each interval uses the exact average
     * tempo from the integrated map. Address only this input's stretcher. */
    static String audio(Part p,long in,long end,int id){
        var keys=p.keys();
        if(!ramp(keys))return "atempo="+Composition.factor(p,SPEED);
        // Redistribute the finite command budget across changing intervals.
        // Long constant-speed tails need only a single rate.
        var times=new TreeSet<>(List.of(in,end));
        int intervals=0;
        for(var key:keys)if(key.param()==SPEED)intervals++;
        for(int i=1;i<intervals;i++){
            long left=Math.max(in,keys.get(i-1).tick()),right=Math.min(end,keys.get(i).tick());
            if(left>=right)continue;
            int steps=Math.clamp(Math.round((right-left)*20./SECOND),1,64/(intervals-1));
            for(int j=0;j<=steps;j++)times.add(left+(right-left)*j/steps);
        }
        String name="rubberband@rate"+id,initial=null;
        var commands=new StringJoiner(";");
        long a=in;
        for(long b:times.tailSet(in+1)){
            String value=num(Math.clamp((b-a)/(clock(keys,100,b)-clock(keys,100,a)),.5,2));
            if(initial==null)initial=value;
            // Short-window Rubber Band buffers about 20 ms of input at 48 kHz.
            // Delay command boundaries by that input latency. Changing atempo
            // in place instead lost samples at every switch in the timing test.
            else commands.add(seconds(a-in+SECOND/50)+" "+name+" tempo "+value);
            a=b;
        }
        if(initial==null)throw new IllegalArgumentException("Empty speed interval");
        return (commands.length()>0?"asetnsamples=n=480:p=0,asendcmd=c='"+commands+"',":"")+name+"=tempo="+initial+":window=short";
    }
}
