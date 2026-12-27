package dev.vclip.gui;

import dev.vclip.ReplayEngine;
import dev.vclip.keybind.Keys;
import java.awt.image.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.controls.KeyBindsScreen;
import net.minecraft.client.input.*;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.lwjgl.system.MemoryUtil;
import static org.lwjgl.glfw.GLFW.*;

/** Minecraft adapter. The dashboard is rasterized on changes, never during gameplay. */
public final class Dashboard extends Screen {
    private static final Identifier TEXTURE=Identifier.fromNamespaceAndPath("vclip","dashboard");
    private static final Identifier VIDEO=Identifier.fromNamespaceAndPath("vclip","program");
    private DynamicTexture program;
    private dev.vclip.edit.Monitor.Frame uploaded;
    private int[] rgba;
    private final Studio ui;
    private final Keys keys;
    private BufferedImage image;
    private DynamicTexture texture;
    private java.nio.IntBuffer pixels;
    private int logicalWidth,logicalHeight,lastX,lastY;
    private long next,nextHover;
    private static final boolean TRACE=Boolean.getBoolean("vclip.matched");
    private boolean first=true;
    private boolean takingShot;
    // First use of Java2D, font fallback and the icon paths can take a second.
    // Prime an isolated view without library scans, decoder or GL access.
    public static void prime(ReplayEngine engine,int width,int height){
        if(width<=0||height<=0)return;
        Thread.ofPlatform().daemon().priority(Thread.MIN_PRIORITY).name("VClip UI warmup").start(()->{
            try{
                int w=Math.min(1920,width),h=Math.min(1080,height);
                double scale=Surface.scale(w,h);
                var studio=new Studio(engine,()->{},()->{},true);
                var raster=new BufferedImage(w,h,BufferedImage.TYPE_INT_ARGB);
                var draw=raster.createGraphics();
                try{
                    draw.scale(scale,scale);
                    studio.draw(draw,(int)Math.round(w/scale),(int)Math.round(h/scale),-1,-1,"");
                }finally{draw.dispose();studio.dispose();}
            }catch(RuntimeException|LinkageError failure){
                System.getLogger("VClip").log(System.Logger.Level.WARNING,"UI warmup failed",failure);
            }
        });
    }
    public Dashboard(ReplayEngine engine,Keys keys){
        super(Component.literal("VClip"));
        this.keys=keys;
        long start=System.nanoTime();
        ui=new Studio(engine,super::onClose,()->minecraft.setScreen(new KeyBindsScreen(this,minecraft.options)));
        if(TRACE)System.out.println("DASH_OPEN "+(System.nanoTime()-start));
        var loader=net.fabricmc.loader.api.FabricLoader.getInstance();
        ui.platform="Fabric Loader "+loader.getModContainer("fabricloader")
                .map(mod->mod.getMetadata().getVersion().getFriendlyString()).orElse("unknown");
        ui.snapshot=()->{
            if(minecraft.level==null){engine.notice("Enter a world to capture a screenshot");return;}
            if(ui.edited){engine.notice("Apply or revert your changes first");return;}
            // Read the world after the dashboard has left the render target.
            takingShot=true;
        };
    }
    public boolean recordingAllowed(){return ui.engine.settings().recordEditor;}
    @Override public boolean isPauseScreen(){return false;}
    @Override public void onClose(){ui.escape();}
    @Override public void removed(){
        ui.dispose();
        releaseTexture();
    }
    private void releaseVideo(){
        if(program!=null)minecraft.getTextureManager().release(VIDEO);
        program=null;uploaded=null;rgba=null;
    }
    private void blitVideo(GuiGraphics graphics,VideoWorkspace movie){
        var frame=movie.s.player.frame;
        if(frame==null||movie.monitorW<=0)return;
        var im=frame.image();
        int w=im.getWidth(),h=im.getHeight();
        if(program==null||program.getPixels().getWidth()!=w||program.getPixels().getHeight()!=h){
            releaseVideo();
            program=new DynamicTexture("VClip preview",w,h,false);
            minecraft.getTextureManager().register(VIDEO,program);
            rgba=new int[w*h];
        }
        if(uploaded!=frame){
            byte[] pixels=((DataBufferByte)im.getRaster().getDataBuffer()).getData();
            for(int i=0,j=0;i<rgba.length;i++,j+=3)
                rgba[i]=0xff000000|((pixels[j]&255)<<16)|((pixels[j+1]&255)<<8)|(pixels[j+2]&255);
            MemoryUtil.memIntBuffer(program.getPixels().getPointer(),rgba.length).put(rgba);
            program.upload();
            uploaded=frame;
        }
        var pose=graphics.pose();
        pose.pushMatrix();
        pose.scale(width/(float)logicalWidth,height/(float)logicalHeight);
        graphics.blit(RenderPipelines.GUI_TEXTURED,VIDEO,movie.monitorX,movie.monitorY,0f,0f,
                movie.monitorW,movie.monitorH,w,h,w,h);
        pose.popMatrix();
    }
    private void releaseTexture(){
        releaseVideo();
        if(texture!=null){minecraft.getTextureManager().release(TEXTURE);texture=null;image=null;pixels=null;}
    }
    private int x(double p){return (int)(p*logicalWidth/width);}
    private int y(double p){return (int)(p*logicalHeight/height);}
    @Override public void render(GuiGraphics graphics,int mouseX,int mouseY,float delta){
        if(takingShot){
            takingShot=false;
            dev.vclip.capture.StillCapture.take(minecraft,ui.engine);
            super.onClose();
            return;
        }
        var win=minecraft.getWindow();
        int pw=win.getWidth(),ph=win.getHeight();
        if(pw<=0 || ph<=0)return;
        double ratio=Math.min(1,Math.min(3840./pw,2160./ph));
        int tw=Math.max(1,(int)Math.round(pw*ratio)),th=Math.max(1,(int)Math.round(ph*ratio));
        if(image==null || tw!=image.getWidth() || th!=image.getHeight()){
            releaseTexture();
            // Rasterize once at physical resolution. MC GUI units only enter at input/blit.
            double scale=Surface.scale(tw,th);
            logicalWidth=(int)Math.round(tw/scale);logicalHeight=(int)Math.round(th/scale);
            image=new BufferedImage(tw,th,BufferedImage.TYPE_INT_ARGB);
            texture=new DynamicTexture("VClip",tw,th,false);
            minecraft.getTextureManager().register(TEXTURE,texture);
            pixels=MemoryUtil.memIntBuffer(texture.getPixels().getPointer(),tw*th);
            next=0;
        }
        int px=x(mouseX),py=y(mouseY);
        if(ui.movie!=null){ui.movie.externalMonitor=true;ui.movie.syncClock();}
        long now=System.nanoTime();
        if((now>=next && (next==0 || ui.movie==null || !ui.movie.idle())) || ui.changed() || (now>=nextHover && (ui.redraw() || px!=lastX || py!=lastY))){
            long paint=System.nanoTime();
            var draw=image.createGraphics();
            try {
                draw.scale(tw/(double)logicalWidth,th/(double)logicalHeight);
                ui.draw(draw,logicalWidth,logicalHeight,px,py,keys.save.getTranslatedKeyMessage().getString());
            }finally{draw.dispose();}
            long copy=System.nanoTime();
            int[] data=((DataBufferInt)image.getRaster().getDataBuffer()).getData();
            for(int i=0;i<data.length;i++){
                int c=data[i];
                data[i]=(c&0xff00ff00)|((c&255)<<16)|((c>>16)&255);
            }
            pixels.clear().put(data);
            long upload=System.nanoTime();
            texture.upload();
            long done=System.nanoTime();
            if(TRACE&&(first||done-paint>20_000_000L))
                System.out.printf("DASH_DRAW %s %s %d %d %d%n",ui.movie==null?"desk":"movie",first,copy-paint,upload-copy,done-upload);
            first=false;
            next=done+(ui.movie==null && ui.engine.live()==null?500000000L:250000000L);
            nextHover=now+33333333L;
            lastX=px;lastY=py;
        }
        // GuiRenderer projects against physical size / GUI scale, while Screen dimensions
        // round up. Cancel that rounding for both the dashboard and the monitor overlay.
        var pose=graphics.pose();
        pose.pushMatrix();
        pose.scale(Surface.projection(pw,width,win.getGuiScale()),Surface.projection(ph,height,win.getGuiScale()));
        graphics.blit(RenderPipelines.GUI_TEXTURED,TEXTURE,0,0,0f,0f,width,height,tw,th,tw,th);
        if(ui.movie!=null&&ui.movie.overlay())blitVideo(graphics,ui.movie);
        else if(program!=null){releaseVideo();next=0;}
        pose.popMatrix();
    }
    @Override public boolean mouseClicked(MouseButtonEvent e,boolean doubleClick){
        if(e.button()==1)ui.context(x(e.x()),y(e.y()));
        if(e.button()==0)ui.click(x(e.x()),y(e.y()));
        return true;
    }
    @Override public boolean mouseDragged(MouseButtonEvent e,double dx,double dy){
        ui.drag(x(e.x()),y(e.y()));return true;
    }
    @Override public boolean mouseReleased(MouseButtonEvent e){
        ui.release(x(e.x()),y(e.y()));return true;
    }
    @Override public boolean mouseScrolled(double mx,double my,double horizontal,double vertical){
        if(vertical!=0)ui.wheel(vertical);return true;
    }
    @Override public boolean charTyped(CharacterEvent event){
        ui.input(event.codepointAsString());return true;
    }
    @Override public boolean keyPressed(KeyEvent e){
        boolean ctrl=(e.modifiers()&(GLFW_MOD_CONTROL|GLFW_MOD_SUPER))!=0;
        String action=switch(e.key()){
            case GLFW_KEY_SPACE->"Play";
            case GLFW_KEY_LEFT->"Previous";
            case GLFW_KEY_RIGHT->"Next";
            case GLFW_KEY_S->ctrl?"Save":"Split";
            case GLFW_KEY_M->"Mark";
            case GLFW_KEY_V->ctrl?null:"Select";
            case GLFW_KEY_A->ctrl?null:"Multi";
            case GLFW_KEY_B->ctrl?null:"Blade";
            case GLFW_KEY_G->ctrl?null:(e.modifiers()&GLFW_MOD_SHIFT)!=0?"Ungroup":"Group";
            case GLFW_KEY_DELETE->"Delete";
            default->null;
        };
        if(action!=null&&ui.movieKey(action))return true;
        switch(e.key()){
            case GLFW_KEY_Z->{if(ctrl)ui.history((e.modifiers()&GLFW_MOD_SHIFT)==0);}
            case GLFW_KEY_Y->{if(ctrl)ui.history(false);}
            case GLFW_KEY_TAB->ui.tab((e.modifiers()&GLFW_MOD_SHIFT)!=0);
            case GLFW_KEY_ESCAPE->ui.escape();
            case GLFW_KEY_ENTER,GLFW_KEY_KP_ENTER->ui.submit();
            case GLFW_KEY_BACKSPACE,GLFW_KEY_DELETE->ui.backspace();
            case GLFW_KEY_A->{if(ctrl)ui.selectAll();}
            case GLFW_KEY_V->{if(ctrl && ui.editing())ui.input(minecraft.keyboardHandler.getClipboard());}
            case GLFW_KEY_C->{if(ctrl&&!ui.selected().isEmpty())minecraft.keyboardHandler.setClipboard(ui.selected());}
            case GLFW_KEY_PAGE_DOWN,GLFW_KEY_DOWN->ui.wheel(-1);
            case GLFW_KEY_PAGE_UP,GLFW_KEY_UP->ui.wheel(1);
        }
        return true;
    }
}
