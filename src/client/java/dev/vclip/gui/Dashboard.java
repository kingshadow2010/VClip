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
    private static final Identifier CLOCK=Identifier.fromNamespaceAndPath("vclip","clock");
    private DynamicTexture program,clockTexture;
    private PlaybackClock clock;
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
    // Only the untouched Home page is handed to this worker. Until the future publishes
    // its hit targets and pixels, input can close the screen but cannot access Studio.
    private static final java.util.concurrent.atomic.AtomicBoolean painting=new java.util.concurrent.atomic.AtomicBoolean();
    private java.util.concurrent.CompletableFuture<BufferedImage> opening;
    private long openingAt;
    private boolean ready;
    private final HomeRefresh refresh = new HomeRefresh();
    public boolean ready(){return ready && !refresh.busy();}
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
    @Override public void onClose(){if(ready())ui.escape();else super.onClose();}
    @Override public void removed(){
        // An abandoned first paint owns only heap objects and an unedited Home page.
        if(ready())ui.dispose();
        refresh.close();
        releaseTexture();
    }
    private void releaseVideo(){
        if(program!=null)minecraft.getTextureManager().release(VIDEO);
        if(clockTexture!=null)minecraft.getTextureManager().release(CLOCK);
        clockTexture=null;clock=null;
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
        if(movie.transport)blitTransport(graphics,movie);
        pose.popMatrix();
    }
    private void blitTransport(GuiGraphics graphics,VideoWorkspace movie){
        int w=PlaybackClock.width(logicalWidth),h=PlaybackClock.HEIGHT;
        // Clock is released with the screen texture on resize. Upload only its small
        // rectangle on a new decoded frame. Skip the 4K control surface entirely.
        if(clockTexture==null){
            int pw=Math.max(1,Math.round(w*image.getWidth()/(float)logicalWidth));
            int ph=Math.max(1,Math.round(h*image.getHeight()/(float)logicalHeight));
            clock=new PlaybackClock(w,pw,ph);
            clockTexture=new DynamicTexture("VClip timecode",pw,ph,false);
            minecraft.getTextureManager().register(CLOCK,clockTexture);
        }
        int[] data=clock.update(movie.s.time,movie.transportDuration);
        var nativeClock=clockTexture.getPixels();
        if(data!=null){
            MemoryUtil.memIntBuffer(nativeClock.getPointer(),data.length).put(data);
            clockTexture.upload();
        }
        int pw=nativeClock.getWidth(),ph=nativeClock.getHeight();
        graphics.blit(RenderPipelines.GUI_TEXTURED,CLOCK,PlaybackClock.X,PlaybackClock.top(logicalHeight),
                0f,0f,w,h,pw,ph,pw,ph);
        int x=movie.ruler.playhead(),y=logicalHeight-216;
        if(x>=0){
            int ink=0xff000000|Canvas.INK;
            graphics.fill(x-1,y+25,x+1,y+177,ink);
            graphics.fill(x-5,y+23,x+5,y+29,ink);
            graphics.fill(x-4,y+22,x+4,y+30,ink);
        }
    }
    private void releaseTexture(){
        releaseVideo();
        if(texture!=null){minecraft.getTextureManager().release(TEXTURE);texture=null;image=null;pixels=null;}
    }
    private int x(double p){return (int)(p*logicalWidth/width);}
    private int y(double p){return (int)(p*logicalHeight/height);}
    private static int[] paint(Studio ui,BufferedImage image,int w,int h,int px,int py,String key){
        var draw=image.createGraphics();
        try{
            draw.scale(image.getWidth()/(double)w,image.getHeight()/(double)h);
            ui.draw(draw,w,h,px,py,key);
        }finally{draw.dispose();}
        int[] data=((DataBufferInt)image.getRaster().getDataBuffer()).getData();
        for(int i=0;i<data.length;i++){
            int c=data[i];
            data[i]=(c&0xff00ff00)|((c&255)<<16)|((c>>16)&255);
        }
        return data;
    }
    private boolean prepare(int tw,int th,int mx,int my){
        if(opening==null){
            if(!painting.compareAndSet(false,true))return false;
            openingAt=System.nanoTime();
            double scale=Surface.scale(tw,th);
            logicalWidth=(int)Math.round(tw/scale);
            logicalHeight=(int)Math.round(th/scale);
            lastX=x(mx);lastY=y(my);
            String key=keys.save.getTranslatedKeyMessage().getString();
            opening=java.util.concurrent.CompletableFuture.supplyAsync(()->{
                try{
                    var firstFrame=new BufferedImage(tw,th,BufferedImage.TYPE_INT_ARGB);
                    paint(ui,firstFrame,logicalWidth,logicalHeight,lastX,lastY,key);
                    return firstFrame;
                }finally{painting.set(false);}
            },task->Thread.ofPlatform().daemon().name("VClip Home").start(task));
            return false;
        }
        if(!opening.isDone())return false;
        try{
            image=opening.join();
        }catch(java.util.concurrent.CompletionException failure){
            System.getLogger("VClip").log(System.Logger.Level.ERROR,"Home paint failed",failure);
            ui.engine.notice("Studio could not open. Check the game log.");
            super.onClose();
            return false;
        }
        opening=null;
        if(image.getWidth()!=tw||image.getHeight()!=th){image=null;return false;}
        ready=true;
        return true;
    }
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
        if(refresh.busy()){
            // Continue showing the previous texture until both its replacement and the
            // matching hit map are ready. No Minecraft objects enter the painter.
            if(!refresh.finished()){
                blit(graphics,pw,ph,image.getWidth(),image.getHeight());
                return;
            }
            try{
                long start=System.nanoTime();
                int[] data=refresh.take();
                pixels.clear().put(data);
                texture.upload();
                long done=System.nanoTime();
                next=done+(ui.engine.live()==null?500000000L:250000000L);
                nextHover=done+33333333L;
                if(TRACE)System.out.printf("DASH_REFRESH %d %d%n",start-refresh.started(),done-start);
            }catch(java.util.concurrent.CompletionException failure){
                System.getLogger("VClip").log(System.Logger.Level.ERROR,"Background Home refresh failed",failure);
                next=0;
            }
            refresh.deliver();
            if(minecraft.screen!=this)return;
        }
        boolean initial=!ready;
        if(initial&&!prepare(tw,th,mouseX,mouseY)){
            graphics.fill(0,0,width,height,0xff101215);
            graphics.drawCenteredString(font,"Opening VClip Studio...",width/2,height/2-4,0xffbef557);
            return;
        }
        if(texture==null || tw!=image.getWidth() || th!=image.getHeight()){
            long allocation=System.nanoTime();
            var prepared=initial?image:null;
            releaseTexture();
            // Rasterize once at physical resolution. MC GUI units only enter at input/blit.
            double scale=Surface.scale(tw,th);
            logicalWidth=(int)Math.round(tw/scale);logicalHeight=(int)Math.round(th/scale);
            image=prepared!=null?prepared:new BufferedImage(tw,th,BufferedImage.TYPE_INT_ARGB);
            texture=new DynamicTexture("VClip",tw,th,false);
            minecraft.getTextureManager().register(TEXTURE,texture);
            pixels=MemoryUtil.memIntBuffer(texture.getPixels().getPointer(),tw*th);
            next=0;
            if(prepared!=null){
                pixels.clear().put(((DataBufferInt)image.getRaster().getDataBuffer()).getData());
                texture.upload();
                long done=System.nanoTime();
                if(TRACE)System.out.printf("DASH_READY %d %d%n",allocation-openingAt,done-allocation);
                next=done+250000000L;
                nextHover=done+33333333L;
                first=false;
            }
        }
        int px=x(mouseX),py=y(mouseY);
        if(ui.movie!=null){ui.movie.externalMonitor=true;ui.movie.syncClock();}
        long now=System.nanoTime();
        if(!initial && ((now>=next && (next==0 || ui.movie==null || !ui.movie.idle())) || ui.changed() || (now>=nextHover && (ui.redraw() || px!=lastX || py!=lastY)))){
            String key=keys.save.getTranslatedKeyMessage().getString();
            if(next!=0 && ui.movie==null && ui.photo==null && ui.page==0 && refresh.allowed()){
                BufferedImage target=image;
                int w=logicalWidth,h=logicalHeight;
                lastX=px;lastY=py;
                refresh.start(()->paint(ui,target,w,h,px,py,key));
                blit(graphics,pw,ph,tw,th);
                return;
            }
            long paint=System.nanoTime();
            int[] data=paint(ui,image,logicalWidth,logicalHeight,px,py,key);
            long copy=System.nanoTime();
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
        blit(graphics,pw,ph,tw,th);
    }
    private void blit(GuiGraphics graphics,int pw,int ph,int tw,int th){
        var win=minecraft.getWindow();
        // GuiRenderer projects against physical size / GUI scale, while Screen dimensions
        // round up. Cancel that rounding for both the dashboard and the monitor overlay.
        var pose=graphics.pose();
        pose.pushMatrix();
        pose.scale(Surface.projection(pw,width,win.getGuiScale()),Surface.projection(ph,height,win.getGuiScale()));
        graphics.blit(RenderPipelines.GUI_TEXTURED,TEXTURE,0,0,0f,0f,width,height,tw,th,tw,th);
        if(!refresh.busy()&&ui.movie!=null&&ui.movie.overlay())blitVideo(graphics,ui.movie);
        else if(program!=null){releaseVideo();next=0;}
        pose.popMatrix();
    }
    @Override public boolean mouseClicked(MouseButtonEvent e,boolean doubleClick){
        if(!ready){return true;}
        if(refresh.defer(()->mouseClicked(e,doubleClick)))return true;
        if(e.button()==1)ui.context(x(e.x()),y(e.y()));
        if(e.button()==0)ui.click(x(e.x()),y(e.y()));
        return true;
    }
    @Override public boolean mouseDragged(MouseButtonEvent e,double dx,double dy){
        if(!ready){return true;}
        if(refresh.defer(()->mouseDragged(e,dx,dy)))return true;
        ui.drag(x(e.x()),y(e.y()));return true;
    }
    @Override public boolean mouseReleased(MouseButtonEvent e){
        if(!ready){return true;}
        if(refresh.defer(()->mouseReleased(e)))return true;
        ui.release(x(e.x()),y(e.y()));return true;
    }
    @Override public boolean mouseScrolled(double mx,double my,double horizontal,double vertical){
        if(!ready){return true;}
        if(refresh.defer(()->mouseScrolled(mx,my,horizontal,vertical)))return true;
        if(vertical!=0)ui.wheel(vertical);return true;
    }
    @Override public boolean charTyped(CharacterEvent event){
        if(!ready){return true;}
        if(refresh.defer(()->charTyped(event)))return true;
        ui.input(event.codepointAsString());return true;
    }
    @Override public boolean keyPressed(KeyEvent e){
        if(!ready){if(e.key()==GLFW_KEY_ESCAPE)super.onClose();return true;}
        if(refresh.defer(()->keyPressed(e)))return true;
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
