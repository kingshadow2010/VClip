package dev.vclip.gui;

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
            return "Version "+p.getProperty("version")+"     /     Minecraft "+p.getProperty("minecraft")+"     /     ";
        }catch(IOException ex){
            System.getLogger("VClip").log(System.Logger.Level.WARNING,"Build information unavailable",ex);
            return "Build information unavailable";
        }
    }

    static void draw(Studio ui){
        int width=Math.min(960,ui.w-10),x=ui.x+(ui.w-width)/2;
        int bottom=ui.H-(ui.edited||ui.engine.applying()?67:0);
        int y=85+Math.max(0,(bottom-85-474)/2);
        ui.sky.paint(ui,x,y,width,166);
        ui.text("VClip Studio",x+28,y+42,36,INK,true,width-220);
        ui.text("Capture, edit and export your Minecraft moments locally.",x+30,y+88,15,INK,false,width-250);
        ui.text(BUILD+ui.platform,x+30,y+130,14,SUB,false,width-225);
        ui.logo(x+width-149,y+28,108);
        ui.text("Creator",x,y+194,19,INK,true,width);
        int half=(width-14)/2;
        credit(ui,x,y+217,half,"Minecraft IGN","qEthernxlz");
        credit(ui,x+half+14,y+217,half,"Discord","king_shadow_20");
        int step=(width+12)/4;
        link(ui,x,y+336,step-12,"GitHub","https://github.com/kingshadow2010/VClip");
        link(ui,x+step,y+336,step-12,"Find on Modrinth","https://modrinth.com/mods?q=VClip");
        link(ui,x+step*2,y+336,step-12,"CurseForge","https://www.curseforge.com/minecraft/mc-mods/vclip");
        link(ui,x+step*3,y+336,step-12,"FFmpeg licensing","https://ffmpeg.org/legal.html");
        ui.round(x,y+397,width,1,0,LINE);
        ui.text("Video and audio processing by FFmpeg   /   License depends on the installed build",x,y+423,14,SUB,false,width);
        ui.text("VClip Studio   ·   No redistribution license specified in this build",x,y+449,13,MUTED,false,width);
    }

    private static void link(Studio ui,int x,int y,int w,String title,String url){
        boolean hot=ui.hit(x,y,w,39,url,()->ui.engine.library.website(url));
        ui.round(x,y,w,39,9,hot?ui.tint(CARD,FIELD):CARD);
        ui.text(title,x+14,y+19,14,hot?ui.accent:INK,true,w-49);
        ui.icon("external",x+w-31,y+11,16,hot?ui.accent:SUB);
    }

    private static void credit(Studio ui,int x,int y,int w,String label,String value){
        boolean hot=ui.hit(x,y,w,100,"Select and copy",()->ui.details(label,value));
        ui.round(x,y,w,100,12,hot?ui.tint(CARD,FIELD):CARD);
        ui.text(label,x+23,y+29,14,GRAY,false,w-54);
        ui.text(value,x+23,y+64,22,hot?ui.accent:INK,true,w-70);
        ui.icon("next",x+w-38,y+43,16,hot?INK:GRAY);
    }
}
