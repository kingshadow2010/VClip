package dev.vclip.gui;

import dev.vclip.edit.*;
import java.util.*;
import java.util.function.Consumer;
import java.util.function.BiConsumer;
import static dev.vclip.edit.Cut.*;
import static dev.vclip.edit.Cut.Param.*;
import static dev.vclip.gui.Canvas.*;

/** The two desks share one immutable clip and one set of editing gestures. */
final class LayerPanel {
    private enum Bank {
        Focus("Focus & detail","Settings","Backdrop blurs the layers below",BLUR,SHARPEN,PIXEL_SIZE,BACKDROP),
        Finish("Light & texture","Recording","Color separation in pixels",GLOW,RGB_SHIFT,GRAIN,NOISE),
        Lens("Lens & motion","camera","Trails mix recent video frames",VIGNETTE,DISTORTION,SHAKE,TRAILS),
        Edges("Transitions","film","Shared audio fades · 0 ms disables",ENTRANCE,FADE_IN,EXIT,FADE_OUT),
        Place("Placement","photo","X and Y are offsets from center",SCALE,X,Y,OPACITY),
        Stack("Blend & key","Overview","Set range above 0 to remove color",BLEND,KEY_RGB,KEY_RANGE,KEY_SOFT),
        Shape("Mask","Recording","Choose a shape to reveal the layer",MASK,MASK_W,MASK_H,ANGLE),
        Center("Mask position","Settings","Offset and soften the mask",MASK_X,MASK_Y,FEATHER,EXPAND),
        ShapeB("Mask B","Recording","Second shape, independent of the first",MASK_B,B_W,B_H,B_ANGLE),
        CenterB("Mask B position","Settings","Offset and soften the second mask",B_X,B_Y,B_FEATHER,B_EXPAND),
        CornersB("Trapezoid B","edit","Independent corners for shape B",B_TOP_LEFT,B_TOP_RIGHT,B_LOWER_LEFT,B_LOWER_RIGHT),
        Corners("Trapezoid","edit","Horizontal corners in the mask box",TOP_LEFT,TOP_RIGHT,LOWER_LEFT,LOWER_RIGHT);
        final String title,icon,hint;
        final List<Param> keys;
        Bank(String title,String icon,String hint,Param... keys){
            this.title=title;this.icon=icon;this.hint=hint;this.keys=List.of(keys);
        }
    }
    private static final List<Bank> EFFECTS=List.of(Bank.Focus,Bank.Finish,Bank.Lens,Bank.Edges);
    private static final List<Bank> LAYERS=List.of(Bank.Place,Bank.Stack,Bank.Shape,Bank.Center,Bank.Corners,Bank.ShapeB,Bank.CenterB,Bank.CornersB,Bank.Edges);
    private final Studio ui;
    private final VideoSession session;
    private final InspectorSliders sliders;
    private Bank effect=Bank.Focus,layer=Bank.Place;
    LayerPanel(Studio ui,VideoSession session,BiConsumer<Part,Param> animate){
        this.ui=ui;this.session=session;sliders=new InspectorSliders(ui,session,animate);
    }
    boolean drag(int x){return sliders.drag(x);}
    void release(){sliders.release();}
    private void set(boolean composite,Bank bank){
        if(composite)layer=bank;else effect=bank;
    }
    void browser(boolean composite,int width,int bottom){
        ui.panel(16,100,width,bottom-100);
        var banks=composite?LAYERS:EFFECTS;
        var p=sliders.current();
        ui.text(composite?"LAYER CONTROLS":"EFFECTS",31,120,12,LILAC,true,width-73);
        if(p!=null)ui.text(laneName(p.lane()),width-27,120,12,SUB,true,34);
        int step=Math.min(47,(bottom-141)/banks.size());
        int y=136;
        for(var b:banks){
            boolean active=b==(composite?layer:effect);
            boolean changed=p!=null&&(b.keys.stream().anyMatch(k->p.value(k)!=k.initial)
                    ||p.keys().stream().anyMatch(k->b.keys.contains(k.param()))||b==Bank.Shape&&p.value(INVERT)>0
                    ||b==Bank.CenterB&&p.value(B_INVERT)>0||b==Bank.ShapeB&&p.value(MASK_MIX)!=0);
            boolean hot=ui.hit(24,y,width-16,step-2,b.hint,()->set(composite,b));
            if(active||hot)ui.round(24,y,width-16,step-2,7,active?FIELD:LINE);
            int cy=y+step/2-1;
            ui.icon(b.icon,34,cy-8,16,active?LILAC:SUB);
            ui.text(b.title,59,cy,13,active?INK:SUB,active,width-83);
            if(changed)ui.dot(width-12,cy,6,LILAC);
            y+=step;
        }
        if(y+31<bottom)ui.text("Dot marks an edited group",32,y+15,12,MUTED,false,width-32);
    }
    private void commit(Part p,Part next){
        if(session.part()!=p){session.status="Layer selection changed";return;}
        if(p.equals(next))return;
        try{session.apply(session.cut().replace(session.selected,next));}
        catch(IllegalArgumentException e){session.status=e.getMessage();}
    }
    private static String label(Param key){
        return switch(key){
            case MASK_W,B_W->"Width %";case MASK_H,B_H->"Height %";case ANGLE,B_ANGLE->"Rotation °";
            case FADE_IN->"In · ms";case FADE_OUT->"Out · ms";
            case KEY_SOFT->"Softness";case KEY_RANGE->"Range";case MASK_X->"Mask X";case MASK_Y->"Mask Y";
            case RGB_SHIFT->"RGB shift";case PIXEL_SIZE->"Pixelate";case DISTORTION->"Distortion";
            case LOWER_LEFT,B_LOWER_LEFT->"Bottom left";case LOWER_RIGHT,B_LOWER_RIGHT->"Bottom right";
            default->{
                String n=key.name().replace('_',' ').toLowerCase(Locale.ROOT);
                yield Character.toUpperCase(n.charAt(0))+n.substring(1);
            }
        };
    }
    private void control(Part p,Param k,int x,int y,int w,int h){
        int v=p.value(k);
        List<String> choices=switch(k){
            case MASK,MASK_B->LayerEffects.SHAPES;
            case ENTRANCE,EXIT->LayerEffects.EDGES;
            case BLEND->LayerEffects.MODES;
            default->List.of();
        };
        if(!choices.isEmpty()){
            ui.button(label(k)+"    /    "+choices.get(v),x,y+2,w,h-4,false,()->
                ui.choose(label(k),choices,choices.get(v),name->{
                    Part next=p.adjust(k,choices.indexOf(name));
                    if(k==ENTRANCE&&p.value(FADE_IN)==0)next=next.adjust(FADE_IN,400);
                    if(k==EXIT&&p.value(FADE_OUT)==0)next=next.adjust(FADE_OUT,400);
                    commit(p,next);
                }));
            ui.icon("down",x+w-23,y+h/2-7,14,SUB);
        }else if(k==KEY_RGB){
            String hex=String.format(Locale.ROOT,"%06X",v);
            ui.button("Key color    #"+hex,x,y+2,w,h-4,false,()->
                ui.edit("Key color","Six hex digits · e.g. 00FF00",hex,text->{
                    if(!text.matches("#?[0-9a-fA-F]{6}"))throw new IllegalArgumentException("Use six hex digits");
                    Part next=p.adjust(KEY_RGB,Integer.parseInt(text.replace("#",""),16));
                    if(p.value(KEY_RANGE)==0)next=next.adjust(KEY_RANGE,12);
                    commit(p,next);
                }));
            ui.g.setColor(new java.awt.Color(v));
            ui.g.fillRoundRect(x+9,y+h/2-6,12,12,4,4);
        }else if(k==VIGNETTE){
            ui.button("Vignette    /    "+(v==0?"Off":"On"),x,y+2,w,h-4,false,()->commit(p,p.adjust(k,1-v)));
        }else if(k==TRAILS&&dev.vclip.storage.Catalog.still(java.nio.file.Path.of(p.source().path()))){
            ui.text("Trails require video",x,y+h/2,12,MUTED,false,w);
        }else sliders.control(p,k,label(k),x,y,w,h);
    }
    private void presets(Part p){
        var store=ui.engine.library.projects();
        ui.choose("Transition presets",List.of("Save as new preset","Apply preset"),"",action->{
            if(action.startsWith("Save")){
                if(p.value(FADE_IN)+p.value(FADE_OUT)==0){ui.message("No transition","Set an entry or exit duration first.");return;}
                ui.edit("New preset","Choose a unique name","",text->{
                    String name=Projects.validate(text);
                    session.inspect(()->{store.saveTransition(name,p);return name;},n->session.status="Saved preset · "+n);
                });
            }else session.inspect(()->store.transitions().recent(),names->{
                if(names.isEmpty()){ui.message("No presets","Save a transition from a clip first.");return;}
                ui.choose("Apply preset",names,"",name->session.inspect(()->store.loadTransition(name),style->commit(p,style.apply(p))));
            });
        });
    }
    void draw(boolean composite,int x,int w,int bottom,Consumer<Part> animate,Runnable add){
        var bank=composite?layer:effect;
        var p=sliders.current();
        if(p==null||!video(p.lane())){
            ui.center("Select a video layer",x,147,w,14,SUB,true);
            ui.button("Insert layer",x,174,w,31,false,add);
            return;
        }
        ui.button(bank.title,x,108,w,27,false,()->{
            var banks=composite?LAYERS:EFFECTS;
            var names=banks.stream().map(b->b.title).toList();
            ui.choose(composite?"Layer controls":"Effects",names,bank.title,name->set(composite,banks.get(names.indexOf(name))));
        });
        ui.icon("down",x+w-26,114,15,SUB);
        int y=139,step=Math.min(42,(bottom-y-39)/bank.keys.size());
        for(var k:bank.keys){
            control(p,k,x,y,w,step);
            y+=step;
        }
        if(y+25<=bottom-36)ui.text(bank.hint,x,y+14,12,MUTED,false,w);
        int half=(w-6)/2;
        switch(bank){
            case Edges->ui.button("Presets",x,bottom-35,half,27,false,()->presets(p));
            case Shape->ui.button(p.value(INVERT)==0?"Invert":"Inverted",x,bottom-35,half,27,p.value(INVERT)!=0,
                    ()->commit(p,p.adjust(INVERT,1-p.value(INVERT))));
            case ShapeB->ui.button(LayerEffects.MASK_MODES.get(p.value(MASK_MIX)),x,bottom-35,half,27,false,()->
                    ui.choose("Combine masks A and B",LayerEffects.MASK_MODES,LayerEffects.MASK_MODES.get(p.value(MASK_MIX)),
                            name->commit(p,p.adjust(MASK_MIX,LayerEffects.MASK_MODES.indexOf(name)))));
            case CenterB->ui.button(p.value(B_INVERT)==0?"Invert B":"Inverted B",x,bottom-35,half,27,p.value(B_INVERT)!=0,
                    ()->commit(p,p.adjust(B_INVERT,1-p.value(B_INVERT))));
            case CornersB->ui.button("Use shape",x,bottom-35,half,27,false,p.value(MASK_B)==4?null:()->commit(p,p.adjust(MASK_B,4)));
            case Place,Center->ui.button("Keyframes",x,bottom-35,half,27,false,p.held()?null:()->animate.accept(p));
            case Corners->ui.button("Use shape",x,bottom-35,half,27,false,p.value(MASK)==4?null:()->commit(p,p.adjust(MASK,4)));
            default->ui.button("Add layer",x,bottom-35,half,27,false,add);
        }
        ui.button("Reset group",x+half+6,bottom-35,half,27,false,()->{
            Part next=p;
            for(var k:bank.keys)next=next.adjust(k,k.initial).clear(k);
            if(bank==Bank.Shape)next=next.adjust(INVERT,0);
            if(bank==Bank.ShapeB)next=next.adjust(MASK_MIX,0);
            if(bank==Bank.CenterB)next=next.adjust(B_INVERT,0);
            commit(p,next);
        });
    }
}
