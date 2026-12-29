package dev.vclip.edit;

import java.util.*;
import static dev.vclip.edit.Composition.*;
import static dev.vclip.edit.Cut.*;
import static dev.vclip.edit.Cut.Param.*;

/** Numeric layer parameters compile to fixed local filters. Time is clip-relative
 * until overlay, where it is relative to the requested playback window. */
public final class LayerEffects {
    private LayerEffects(){}
    public static final List<String> SHAPES=List.of("Off","Rectangle","Ellipse","Diamond","Trapezoid");
    public static final List<String> MODES=List.of("Normal","Screen","Multiply");
    public static final List<String> EDGES=List.of("Dissolve","Black","Wipe","Slide","Zoom","Blur");

    static void texture(Part p,List<String> out,int i,boolean still){
        // Colorkey replaces alpha. Multiply its result by the incoming alpha
        // so a transparent PNG cannot acquire an opaque background.
        if(p.value(KEY_RANGE)>0){
            String hex=String.format(Locale.ROOT,"0x%06x",p.value(KEY_RGB));
            out.add("format=rgba,split=3[pix"+i+"][orig"+i+"][key"+i+"];[orig"+i+"]alphaextract[old"+i+
                    "];[key"+i+"]colorkey=color="+hex+":similarity="+factor(p,KEY_RANGE)+":blend="+factor(p,KEY_SOFT)+
                    ",alphaextract[new"+i+"];[old"+i+"][new"+i+"]blend=all_mode=multiply[keep"+i+
                    "];[pix"+i+"][keep"+i+"]alphamerge");
        }
        if(p.value(PIXEL_SIZE)>1)out.add("pixelize=w="+p.value(PIXEL_SIZE)+":h="+p.value(PIXEL_SIZE));
        if(p.value(DISTORTION)!=0)out.add("lenscorrection=k1="+factor(p,DISTORTION));
        if(p.value(GRAIN)>0)out.add("noise=alls="+p.value(GRAIN)+":allf=t+u:all_seed=42:c3s=0");
        if(p.value(NOISE)>0)out.add("noise=c0s="+p.value(NOISE)+":c0_seed=55:c0f=u");
        if(p.value(RGB_SHIFT)>0)out.add("format=rgba,rgbashift=rh="+p.value(RGB_SHIFT)+":bh=-"+p.value(RGB_SHIFT));
        if(p.value(BLUR)>0)out.add("gblur=sigma="+p.value(BLUR));
        if(p.value(SHARPEN)>0)out.add("unsharp=5:5:"+p.value(SHARPEN));
        if(p.value(VIGNETTE)>0)out.add("vignette");
        if(p.value(GLOW)>0){
            String amount=factor(p,GLOW);
            out.add("format=gbrap,split[core"+i+"][soft"+i+"];[soft"+i+"]gblur=sigma=10:planes=7[halo"+i+
                    "];[core"+i+"][halo"+i+"]blend=c0_mode=screen:c1_mode=screen:c2_mode=screen:c0_opacity="+
                    amount+":c1_opacity="+amount+":c2_opacity="+amount);
        }
        if(!still&&p.value(TRAILS)>1)out.add("tmix=frames="+p.value(TRAILS)+":weights=1");
        if(p.value(OPACITY)!=100&&!keyed(p,OPACITY))out.add("format=rgba,colorchannelmixer=aa="+factor(p,OPACITY));
    }
    static boolean keyed(Part p,Param key){
        return p.keys().stream().anyMatch(k->k.param()==key);
    }
    private static String at(Part p,Param key){
        return "("+animated(p,key,p.start()).replaceAll("\\bt\\b","T")+")";
    }
    public static final List<String> MASK_MODES=List.of("Intersect", "Union", "Subtract B");
    private record Mask(Param kind, Param xOffset, Param yOffset, Param width, Param height,
                        Param angle, Param feather, Param expand, Param invert,
                        Param topLeft, Param topRight, Param bottomLeft, Param bottomRight) {}
    private static final Mask FIRST=new Mask(MASK,MASK_X,MASK_Y,MASK_W,MASK_H,ANGLE,FEATHER,EXPAND,
            INVERT,TOP_LEFT,TOP_RIGHT,LOWER_LEFT,LOWER_RIGHT);
    private static final Mask SECONDARY=new Mask(MASK_B,B_X,B_Y,B_W,B_H,B_ANGLE,B_FEATHER,B_EXPAND,
            B_INVERT,B_TOP_LEFT,B_TOP_RIGHT,B_LOWER_LEFT,B_LOWER_RIGHT);

    // Each expression computes coverage in layer space, independent of source alpha.
    // Apply source alpha and opacity once, after combining the two coverages.
    private static String masks(Part p){
        if(p.value(MASK)==0)return shape(p,SECONDARY);
        String a=shape(p,FIRST);
        if(p.value(MASK_B)==0)return a;
        String b=shape(p,SECONDARY);
        return switch(p.value(MASK_MIX)){
            case 0->"min("+a+","+b+")";
            case 1->"max("+a+","+b+")";
            case 2->"("+a+"*(1-"+b+"))";
            default->throw new IllegalArgumentException("Unknown mask combination");
        };
    }
    private static String shape(Part p, Mask mask){
        double a=Math.toRadians(p.value(mask.angle));
        String x="(X/W-0.5-"+at(p,mask.xOffset)+")",y="(Y/H-0.5-"+at(p,mask.yOffset)+")";
        // Coordinates are fractions of layer width/height. Rotate in pixel space.
        String u="(("+x+"*"+Math.cos(a)+"+"+y+"*H/W*"+Math.sin(a)+")*2/"+at(p,mask.width)+")";
        String v="(("+y+"*"+Math.cos(a)+"-"+x+"*W/H*"+Math.sin(a)+")*2/"+at(p,mask.height)+")";
        String distance=switch(p.value(mask.kind)){
            case 1->"max(abs(ld(0)),abs(ld(1)))";
            case 2->"hypot(ld(0),ld(1))";
            case 3->"abs(ld(0))+abs(ld(1))";
            case 4->{
                // Interpolate independent left and right edges from top to bottom.
                String left=edge(p,mask.topLeft,mask.bottomLeft),right=edge(p,mask.topRight,mask.bottomRight);
                yield "max(abs(ld(1)),1+max("+left+"-ld(0),ld(0)-"+right+"))";
            }
            default->throw new IllegalArgumentException("Unknown mask");
        };
        String margin="("+(1+p.value(mask.expand)/100.)+"-("+distance+"))";
        String alpha=p.value(mask.feather)==0?"gt("+margin+",0)":"clip(0.5+"+margin+"/"+factor(p,mask.feather)+",0,1)";
        return "(st(0,"+u+");st(1,"+v+");"+(p.value(mask.invert)==0?"":"1-")+alpha+")";
    }
    private static String edge(Part p,Param top,Param bottom){
        return "("+((p.value(top)+p.value(bottom)-100)/100.)+"+ld(1)*"+((p.value(bottom)-p.value(top))/100.)+")";
    }
    private static long ticks(Part p,boolean in){
        return Math.min(p.length(),p.value(in?FADE_IN:FADE_OUT)*SECOND/1000);
    }
    /** Visibility ramps from zero to one on entry and one to zero on exit. */
    private static String ramp(Part p,boolean in,String time){
        String elapsed=in?time:"("+seconds(p.length())+"-"+time+")";
        return "clip("+elapsed+"/"+seconds(ticks(p,in))+",0,1)";
    }
    static void matte(Part p,List<String> out,int i){
        var factors=new ArrayList<String>();
        if(p.value(MASK)!=0||p.value(MASK_B)!=0)factors.add(masks(p));
        if(keyed(p,OPACITY))factors.add(at(p,OPACITY));
        for(boolean in:new boolean[]{true,false}){
            if(ticks(p,in)==0||p.value(in?ENTRANCE:EXIT)!=2)continue;
            factors.add("lt(X/W,"+ramp(p,in,"T")+")");
        }
        if(factors.isEmpty())return;
        out.add("split[color"+i+"][matte"+i+"];[matte"+i+"]alphaextract,geq=lum='lum(X,Y)*"+
                String.join("*",factors)+"':interpolation=nearest[cutout"+i+"];[color"+i+
                "][cutout"+i+"]alphamerge,format=yuva420p");
    }
    static void transition(Part p,List<String> out,int i){
        for(boolean in:new boolean[]{true,false}){
            long length=ticks(p,in);
            if(length==0)continue;
            int kind=p.value(in?ENTRANCE:EXIT);
            if(kind==2||kind==3)continue;
            String amount=ramp(p,in,"T");
            if(kind==4){
                String f="(0.55+0.45*"+amount+")";
                String xy="((X-W/2)*"+f+"+W/2,(Y-H/2)*"+f+"+H/2)";
                out.add("geq=lum='lum"+xy+"':cb='cb"+xy+"':cr='cr"+xy+"':a='alpha"+xy+
                        "':enable='lt("+ramp(p,in,"t")+",1)'");
            }
            if(kind==5){
                String id=i+(in?"enter":"exit");
                out.add("split[sharp"+id+"][blur"+id+"];[blur"+id+"]gblur=sigma=12[soft"+id+
                    "];[sharp"+id+"][soft"+id+"]blend=all_expr='A*"+amount+"+B*(1-"+amount+")'");
            }
            out.add("fade=t="+(in?"in:st=0":"out:st="+seconds(p.length()-length))+
                    ":d="+seconds(length)+(kind==1?"":":alpha=1"));
        }
    }
    /** Apply motion after the matte, so an animated cutout keeps its edges.
     * Size changes happen immediately before overlay. Upstream filters operate
     * on a fixed canvas and can reuse their buffers between frames. */
    static void transform(Part p,List<String> out,int peak){
        if(p.value(ROTATION)!=0||keyed(p,ROTATION)){
            String size="'2*ceil(hypot(iw,ih)/2)'";
            out.add("rotate=angle='("+animated(p,ROTATION,p.start())+")*100*PI/180':ow="+size+":oh="+size+":c=black@0");
        }
        if(keyed(p,SCALE)){
            String ratio="("+animated(p,SCALE,p.start())+")*100/"+peak;
            out.add("scale=w='max(2,2*round(iw*"+ratio+"/2))':h=-2:eval=frame,setsar=1");
        }
    }
    static void overlay(List<String> out,Part p,long seek,long start,int i,int layer){
        String prior="[base"+layer+"]",next="[base"+(layer+1)+"]";
        String active=":enable='gte(t,"+seconds(start)+")*lt(t,"+seconds(p.end()-seek)+")'";
        String clock="(t-("+seconds(p.start()-seek)+"))";
        String x="(W-w)/2+W*"+animated(p,X,seek),y="(H-h)/2+H*"+animated(p,Y,seek);
        if(p.value(SHAKE)>0||keyed(p,SHAKE)){
            String amount=animated(p,SHAKE,seek);
            x+="+W*"+amount+"*sin(47*"+clock+")*cos(13*"+clock+")";
            y+="+H*"+amount+"*sin(31*"+clock+")*cos(21*"+clock+")";
        }
        for(boolean in:new boolean[]{true,false})
            if(ticks(p,in)>0&&p.value(in?ENTRANCE:EXIT)==3){
                String v=ramp(p,in,clock);
                x="("+x+")*"+v+"+"+(in?"(-w)":"W")+"*(1-"+v+")";
            }
        if(p.value(BACKDROP)>0){
            out.add(prior+"gblur=sigma="+p.value(BACKDROP)+active+"[bg"+i+"]");
            prior="[bg"+i+"]";
        }
        String position="overlay=x='"+x+"':y='"+y+"':eof_action=repeat"+active;
        if(p.value(BLEND)==0){
            out.add(prior+"[v"+i+"]"+position+next);
        }else{
            // A neutral plate preserves pixels outside the layer. Both operations
            // are linear in the upper color, so this also handles partial alpha.
            boolean screen=p.value(BLEND)==1;
            out.add(prior+"split[under"+i+"][plate"+i+"]");
            out.add("[plate"+i+"]drawbox=color="+(screen?"black":"white")+":t=fill[blank"+i+"]");
            out.add("[blank"+i+"][v"+i+"]"+position+",format=gbrp[over"+i+"]");
            out.add("[under"+i+"]format=gbrp[lower"+i+"]");
            out.add("[lower"+i+"][over"+i+"]blend=all_mode="+(screen?"screen":"multiply")+",format=yuv420p"+next);
        }
    }
}
