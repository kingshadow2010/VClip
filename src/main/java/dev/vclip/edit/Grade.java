package dev.vclip.edit;

import java.util.*;
import static dev.vclip.edit.Cut.*;
import static dev.vclip.edit.Cut.Param.*;

/** The inspector, bypass monitor and renderer share the same supported parameter set. */
public final class Grade {
    private Grade(){}
    public enum Bank {
        Primary("Primaries",LIFT,GAMMA,GAIN,OFFSET),
        Light("Light",EXPOSURE,BRIGHTNESS,CONTRAST,PIVOT),
        Tone("Tonal range",BLACKS,SHADOWS,HIGHLIGHTS,WHITES),
        Balance("White balance",TEMPERATURE,TINT,HUE,SATURATION),
        Channels("Channels and vignette",RED,GREEN,BLUE,VIGNETTE),
        Red("Red curve",RED_LOW,RED_MID,RED_HIGH),
        Green("Green curve",GREEN_LOW,GREEN_MID,GREEN_HIGH),
        Blue("Blue curve",BLUE_LOW,BLUE_MID,BLUE_HIGH),
        Warm("Hue · warm",RED_HUE,YELLOW_HUE,MAGENTA_HUE),
        Cool("Hue · cool",GREEN_HUE,CYAN_HUE,BLUE_HUE),
        WarmSat("Saturation · warm",RED_SAT,YELLOW_SAT,MAGENTA_SAT),
        CoolSat("Saturation · cool",GREEN_SAT,CYAN_SAT,BLUE_SAT),
        Shadows("Shadows wheel",LOW_ANGLE,LOW_AMOUNT),
        Mids("Midtones wheel",MID_ANGLE,MID_AMOUNT),
        Lights("Highlights wheel",HIGH_ANGLE,HIGH_AMOUNT),
        Looks("3D LUT");
        public final String label;
        public final List<Param> controls;
        Bank(String label,Param... controls){this.label=label;this.controls=List.of(controls);}
    }
    public static Part reset(Part p){
        var settings=new EnumMap<Param,Integer>(Param.class);
        settings.putAll(p.settings());
        for(var bank:Bank.values())settings.keySet().removeAll(bank.controls);
        var remaining=p.keys().stream().filter(k->k.param()!=BRIGHTNESS&&k.param()!=SATURATION).toList();
        return new Part(p.source(),p.lane(),p.start(),p.offset(),p.length(),settings,remaining,p.group());
    }
    public static Cut bypass(Cut cut,int index){
        if(index<0||index>=cut.parts().size())return cut;
        var parts=new ArrayList<>(cut.parts());
        parts.set(index,reset(parts.get(index)));
        return new Cut(cut.version(),cut.fps(),cut.tracks(),parts,cut.markers(),cut.output(),cut.masterDb());
    }
    private static double unit(Part p,Param k){return p.value(k)/100.;}
    private static boolean changed(Part p,Bank b){
        return b.controls.stream().anyMatch(k->p.value(k)!=k.initial);
    }
    private static String decimal(double n){return String.format(Locale.ROOT,"%.5f",n);}
    private static String curve(Part p,Bank channel){
        var k=channel.controls;
        return "'0/0 0.25/"+unit(p,k.get(0))+" 0.5/"+unit(p,k.get(1))+" 0.75/"+unit(p,k.get(2))+" 1/1'";
    }
    private static void wheel(List<String> chain,Part p,Bank bank,String zone){
        double value=unit(p,bank.controls.get(1))*.45;
        if(value==0)return;
        double hue=Math.toRadians(p.value(bank.controls.getFirst()));
        chain.add("colorbalance=r"+zone+"="+decimal(value*Math.cos(hue))+
                ":g"+zone+"="+decimal(value*Math.cos(hue-2*Math.PI/3))+
                ":b"+zone+"="+decimal(value*Math.cos(hue+2*Math.PI/3)));
    }
    private static final Param[] HUES={RED_HUE,YELLOW_HUE,GREEN_HUE,CYAN_HUE,BLUE_HUE,MAGENTA_HUE};
    private static final Param[] SAT={RED_SAT,YELLOW_SAT,GREEN_SAT,CYAN_SAT,BLUE_SAT,MAGENTA_SAT};
    static void filters(Part p,List<String> chain,long origin){
        if(p.look()!=null)chain.add(p.look().filter());
        if(p.value(LIFT)!=0||p.value(GAIN)!=100||p.value(OFFSET)!=0||p.value(BLACKS)!=0||p.value(WHITES)!=0){
            // Endpoint trims taper into the outer quarter of the tonal range.
            var points=new StringJoiner(" ");
            for(int i=0;i<=8;i++){
                double x=i/8.;
                double y=unit(p,OFFSET)+unit(p,LIFT)*(1-x)+unit(p,GAIN)*x+
                        .25*(unit(p,BLACKS)*Math.max(0,1-x*4)+unit(p,WHITES)*Math.max(0,4*x-3));
                points.add(x+"/"+decimal(Math.clamp(y,0,1)));
            }
            chain.add("curves=all='"+points+"'");
        }
        double pivot=(.5-unit(p,PIVOT))*(unit(p,CONTRAST)-1);
        if(LayerEffects.keyed(p,BRIGHTNESS)||LayerEffects.keyed(p,SATURATION)){
            chain.add("eq=eval=frame:brightness='clip("+Composition.animated(p,BRIGHTNESS,origin)+
                    "+("+pivot+"),-1,1)':contrast="+unit(p,CONTRAST)+":saturation='"+
                    Composition.animated(p,SATURATION,origin)+"':gamma="+unit(p,GAMMA));
        }else if(p.value(BRIGHTNESS)!=0||p.value(CONTRAST)!=100||p.value(SATURATION)!=100||p.value(GAMMA)!=100)
            chain.add("eq=brightness="+Math.clamp(unit(p,BRIGHTNESS)+pivot,-1,1)+":contrast="+unit(p,CONTRAST)+
                    ":saturation="+unit(p,SATURATION)+":gamma="+unit(p,GAMMA));
        if(p.value(EXPOSURE)!=0)chain.add("exposure=exposure="+unit(p,EXPOSURE));
        if(p.value(HUE)!=0)chain.add("hue=h="+p.value(HUE));
        if(p.value(SHADOWS)!=0||p.value(HIGHLIGHTS)!=0){
            double low=unit(p,SHADOWS),high=unit(p,HIGHLIGHTS);
            chain.add("colorbalance=rs="+low+":gs="+low+":bs="+low+":rh="+high+":gh="+high+":bh="+high);
        }
        if(p.value(TEMPERATURE)!=0||p.value(TINT)!=0||p.value(RED)!=0||p.value(GREEN)!=0||p.value(BLUE)!=0){
            double warm=p.value(TEMPERATURE)/200.;
            chain.add("colorchannelmixer=rr="+Math.max(0,1+warm+p.value(RED)/100.)+
                ":gg="+Math.max(0,1-p.value(TINT)/200.+p.value(GREEN)/100.)+
                ":bb="+Math.max(0,1-warm+p.value(BLUE)/100.));
        }
        wheel(chain,p,Bank.Shadows,"s");
        wheel(chain,p,Bank.Mids,"m");
        wheel(chain,p,Bank.Lights,"h");
        if(changed(p,Bank.Red)||changed(p,Bank.Green)||changed(p,Bank.Blue)){
            chain.add("curves=r="+curve(p,Bank.Red)+":g="+curve(p,Bank.Green)+":b="+curve(p,Bank.Blue));
        }
        for(int i=0;i<6;i++){
            if(p.value(HUES[i])!=0||p.value(SAT[i])!=0)
                chain.add("huesaturation=colors="+"rygcbm".charAt(i)+":hue="+p.value(HUES[i])+
                        ":saturation="+unit(p,SAT[i]));
        }
    }
}
