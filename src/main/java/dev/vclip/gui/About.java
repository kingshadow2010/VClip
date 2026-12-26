package dev.vclip.gui;

import java.awt.Color;
import java.awt.GradientPaint;
import java.io.IOException;
import java.util.Properties;
import static dev.vclip.gui.StudioShell.*;

final class About {
    private static final String BUILD=build();
    private static String build(){
        Properties p=new Properties();
        try(var in=About.class.getResourceAsStream("/dev/vclip/build.properties")){
            if(in==null)throw new IOException("Missing build metadata");
            p.load(in);
            return "Version "+p.getProperty("version")+"     /     Minecraft "+p.getProperty("minecraft")+"     /     Fabric";
        }catch(IOException ex){
            System.getLogger("VClip").log(System.Logger.Level.WARNING,"Build information unavailable",ex);
            return "Build information unavailable";
        }
    }

    static void draw(Studio ui){
        int width=Math.min(840,ui.w-20), x=ui.x+(ui.w-width)/2;
        int bottom=ui.H-(ui.edited||ui.engine.applying()?67:0);
        int y=82+Math.max(0,(bottom-82-424)/2);
        var g=ui.g;
        g.setPaint(new GradientPaint(x,y,new Color(0x16171a),x+width,y+175,new Color(0x282c25)));
        g.fillRoundRect(x,y,width,178,32,32);
        // Echo the angular V from the navigation rail.
        for(int i=3;i>=0;i--){
            int left=x+width-196+18*i;
            g.setColor(i==0?new Color(LIME):new Color(193,250,53,42));
            g.fillPolygon(new int[]{left,left+34,left+68,left+102,left+136,left+85,left+51},
                    new int[]{y+38,y+38,y+106,y+38,y+38,y+140,y+140},7);
        }
        ui.text("VClip Studio",x+30,y+53,34,INK,true,width-270);
        ui.text("Instant replay, screenshots and editing in Minecraft",x+32,y+96,16,INK,false,width-270);
        ui.text(BUILD,x+32,y+140,14,GRAY,false,width-270);
        ui.text("Credits",x,y+221,22,INK,true,width);
        int half=(width-14)/2;
        credit(ui,x,y+250,half,"Creator  /  Minecraft IGN","qEthernxlz");
        credit(ui,x+half+14,y+250,half,"Discord","king_shadow_20");
        ui.text("Video and audio processing by FFmpeg",x,y+390,14,GRAY,false,width);
    }

    private static void credit(Studio ui,int x,int y,int w,String label,String value){
        boolean hot=ui.hit(x,y,w,100,"Select and copy",()->ui.details(label,value));
        ui.round(x,y,w,100,12,hot?0x292929:CHROME);
        ui.text(label,x+23,y+29,14,GRAY,false,w-54);
        ui.text(value,x+23,y+64,22,hot?LIME:INK,true,w-70);
        ui.icon("next",x+w-38,y+43,16,hot?INK:GRAY);
    }
}
