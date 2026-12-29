package dev.vclip.gui;

import dev.vclip.edit.VideoSession;
import dev.vclip.storage.Catalog;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.geom.Path2D;
import java.nio.file.Path;
import java.util.*;
import java.util.function.Supplier;
import static dev.vclip.edit.Cut.*;
import static dev.vclip.edit.Cut.Param.*;
import static dev.vclip.gui.Canvas.*;
import static dev.vclip.gui.VideoWorkspace.*;

/** Source-anchored channels share one clip-local graph. The curve is only
 * resampled on an edit, a resize or a channel change, never per video frame. */
final class MotionPanel {
    private final Studio ui;
    private final VideoSession s;
    private final TimelinePane ruler;
    private Param channel=SPEED,cachedChannel;
    private int width,height;
    private Part cached;
    private Path2D path;
    boolean open;

    MotionPanel(Studio ui,VideoSession s,TimelinePane ruler){
        this.ui=ui;this.s=s;this.ruler=ruler;
    }
    private List<Param> channels(Part p){
        var out=new ArrayList<Param>();
        if(!p.held()&&!Catalog.still(Path.of(p.source().path())))out.add(SPEED);
        if(video(p.lane()))out.addAll(List.of(X,Y,SCALE,ROTATION,OPACITY,MASK_X,MASK_Y,MASK_W,MASK_H,B_X,B_Y,B_W,B_H,BRIGHTNESS,SATURATION,SHAKE));
        if(p.source().audio())out.add(VOLUME);
        return out;
    }
    void show(Part p,Param initial){
        open=true;channel=initial;
        if(!channels(p).contains(channel))channel=channels(p).getFirst();
    }
    private void change(Supplier<Part> task){
        try{s.apply(s.cut().replace(s.selected,task.get()));ruler.follow();}
        catch(IllegalArgumentException ex){s.status=ex.getMessage();}
    }
    private void go(long when){s.seek(when);ruler.follow();}
    private String unit(){return channel==ROTATION?"°":"%";}
    private void point(Part p,Key k){
        var options=List.of("Go to point","Move to playhead","Copy to playhead","Delete point");
        ui.choose(label(channel)+"  /  "+clock(p.timeline(k))+"  /  "+k.value()+unit(),options,"",op->{
            switch(options.indexOf(op)){
                case 0->go(p.timeline(k));
                case 1,2->change(()->p.transfer(k,s.time,options.indexOf(op)==2));
                case 3->change(()->p.remove(k));
            }
        });
    }
    private void points(Part p){
        var points=p.keys().stream().filter(k->k.param()==channel).toList();
        var options=new ArrayList<String>();
        for(var k:points)options.add((options.size()+1)+"   "+clock(p.timeline(k))+"   ·   "+k.value()+unit()+"   "+k.curve());
        options.add("Clear channel");
        ui.choose(label(channel)+"  /  Points",options,"",op->{
            int index=options.indexOf(op);
            if(index==points.size())change(()->p.clear(channel));
            else point(p,points.get(index));
        });
    }
    private void set(Part p){
        long time=s.time;
        var names=List.of("Linear","Ease in","Ease out","Smooth S","Custom Bézier");
        ui.choose("Curve to next point",names,"",name->{
            int i=names.indexOf(name);
            var curve=Curve.values()[Math.min(i,3)];
            boolean custom=i==4;
            String hint=channel.min+" to "+channel.max+unit()+(custom?" · value, handle 1, handle 2 (0–100)":"");
            ui.edit(label(channel)+"  /  "+clock(time),hint,p.sample(channel,time)+(custom?", 0, 100":""),v->{
                String[] args=v.split(",",-1);
                if(args.length!=(custom?3:1))throw new IllegalArgumentException(hint);
                int value=Integer.parseInt(args[0].strip());
                int a=custom?Integer.parseInt(args[1].strip()):0;
                int b=custom?Integer.parseInt(args[2].strip()):curve==Curve.Bezier?100:0;
                Part next=p.key(channel,time,value,curve,a,b);
                s.apply(s.cut().replace(s.selected,next));
                if(channel==SPEED){
                    long tick=Math.min(p.source().duration(),p.sourceAt(time));
                    go(next.timeline(new Key(channel,tick,value,curve)));
                }
            });
        });
    }
    private void timing(Part p){
        var options=new ArrayList<String>();
        if(channels(p).contains(SPEED)){
            options.addAll(List.of("Constant speed","Accelerate   50 → 200%","Brake   200 → 50%",
                "Slow center   200 → 50 → 200%","Fast center   50 → 200 → 50%","Clear ramp"));
            options.add(p.reversed()?"Play forward":"Reverse playback");
            if(video(p.lane()))options.add("Freeze frames at playhead");
        }
        options.addAll(List.of("Fade in","Fade out"));
        if(video(p.lane())&&channels(p).contains(SPEED))options.add("Frame interpolation");
        ui.choose("Timing  /  Presets replace speed points",options,"",choice->{
            switch(choice){
                case "Frame interpolation"->{
                    var modes=List.of("Repeat   ·   fastest","Blend   ·   soft motion","Motion compensation   ·   slow");
                    ui.choose("Fallback   /   Blend, then repeat",modes,modes.get(p.value(INTERPOLATION)),
                            selected->change(()->p.adjust(INTERPOLATION,modes.indexOf(selected))));
                }
                case "Constant speed"->ui.edit("Constant speed","50 to 200% · replaces speed curve",""+p.value(SPEED),
                    v->s.apply(s.cut().replace(s.selected,p.clear(SPEED).adjust(SPEED,Integer.parseInt(v)))));
                case "Accelerate   50 → 200%"->change(()->p.ramp(50,200));
                case "Brake   200 → 50%"->change(()->p.ramp(200,50));
                case "Slow center   200 → 50 → 200%"->change(()->p.ramp(200,50,200));
                case "Fast center   50 → 200 → 50%"->change(()->p.ramp(50,200,50));
                case "Clear ramp"->change(()->p.clear(SPEED));
                case "Reverse playback","Play forward"->change(p::reverse);
                case "Freeze frames at playhead"->ui.edit("Hold current picture","Frames to replace · silent · inside this clip",
                    ""+Math.max(1,Math.min(s.cut().fps(),(p.end()-s.time)/s.cut().frame())),v->{
                        int index=s.selected;
                        var next=s.cut().freeze(index,s.time,Integer.parseInt(v)*s.cut().frame());
                        s.apply(next);
                        s.selected=index+(s.time>p.start()?1:0);
                        open=false;
                    });
                default->{
                    Param key=choice.equals("Fade in")?FADE_IN:FADE_OUT;
                    ui.edit(choice,"0 to 5000 ms",""+p.value(key),v->
                        s.apply(s.cut().replace(s.selected,p.adjust(key,Integer.parseInt(v)))));
                }
            }
        });
    }
    private int y(int value,int h){return (int)Math.round((channel.max-value)*(double)h/(channel.max-channel.min));}
    private void graph(Part p,int x,int top,int w,int h){
        ui.round(x-6,top-6,w+12,h+12,6,0x101317);
        for(int j=1;j<4;j++)ui.round(x+w*j/4,top,1,h,0,LINE);
        ui.round(x,top+y(channel.initial,h),w,1,0,LINE);
        if(cached!=p||cachedChannel!=channel||width!=w||height!=h){
            cached=p;cachedChannel=channel;width=w;height=h;
            path=new Path2D.Double();
            for(int i=0;i<=w;i++){
                double v=(channel.max-p.sampleValue(channel,p.start()+p.length()*i/w))*h/(channel.max-channel.min);
                if(i==0)path.moveTo(i,v);else path.lineTo(i,v);
            }
        }
        var g=(java.awt.Graphics2D)ui.g.create();
        try{
            g.translate(x,top);g.setStroke(new BasicStroke(2f));
            g.setColor(new Color(LILAC));g.draw(path);
        }finally{g.dispose();}
        if(s.time>=p.start()&&s.time<=p.end())ui.round(x+(int)((s.time-p.start())*w/p.length()),top,1,h,0,INK);
        ui.hit(x-5,top-5,w+10,h+10,"Seek within selection",()->
            go(Math.clamp(s.cut().nearest(p.start()+Math.clamp(ui.clickX-x,0,w)*p.length()/w),p.start(),p.end())));
        for(var k:p.keys())if(k.param()==channel){
            long tick=p.timeline(k);
            if(tick<p.start()||tick>p.end())continue;
            int px=x+(int)((tick-p.start())*w/p.length()),py=top+y(k.value(),h);
            boolean hot=ui.hit(px-6,py-6,13,13,clock(tick)+"  /  "+k.value()+unit()+"  /  "+k.curve(),()->point(p,k));
            ui.dot(px,py,11,BG);ui.dot(px,py,hot?10:7,hot?INK:MINT);
        }
    }
    void draw(int x,int w,int bottom){
        Part p=s.part();
        var keys=channels(p);
        if(!keys.contains(channel))channel=keys.getFirst();
        var labels=keys.stream().map(VideoWorkspace::label).toList();
        ui.button("Back",x,108,54,26,false,()->open=false);
        ui.button(label(channel),x+60,108,w-60,26,false,()->
            ui.choose("Animation channel",labels,label(channel),name->channel=keys.get(labels.indexOf(name))));
        ui.icon("down",x+w-24,114,14,SUB);
        int line=bottom-76;
        graph(p,x+6,148,w-12,line-161);
        ui.text(p.sample(channel,Math.clamp(s.time,p.start(),p.end()))+unit()+"   /   "+clock(p.length()),x+1,line,12,SUB,true,w);
        boolean inside=s.time>=p.start()&&s.time<=p.end();
        ui.button("Set point",x,line+13,w/2-3,25,true,inside?()->set(p):null);
        ui.button("Points",x+w/2+3,line+13,w-w/2-3,25,false,p.keys().stream().anyMatch(k->k.param()==channel)?()->points(p):null);
        ui.button("Timing & presets",x,line+43,w,25,false,()->timing(p));
    }
}
