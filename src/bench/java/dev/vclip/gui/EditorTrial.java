package dev.vclip.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import dev.vclip.storage.Catalog;

/** Test-only driver for the isolated benchmark instance. */
public final class EditorTrial {
    public static int step(Minecraft mc,Dashboard screen,double t,int stage){
        if(!screen.ready())return stage;
        Studio ui;
        try{
            var field=Dashboard.class.getDeclaredField("ui");
            field.setAccessible(true);
            ui=(Studio)field.get(screen);
        }catch(ReflectiveOperationException error){throw new IllegalStateException(error);}
        if(stage==6){
            var lib=ui.engine.library;
            var entry=lib.media.stream().filter(e->!Catalog.still(e.path())&&e.name().startsWith("VClip-")
                    &&lib.detail(e)!=null&&lib.detail(e).info()!=null&&lib.detail(e).info().duration()>=15).findFirst();
            if(entry.isEmpty())return stage;
            ui.editMovie(entry.get());
            ui.dirty=true;
            return 7;
        }
        var s=ui.movie.s;
        if(stage==7&&t>18){
            if(s.player.frame==null)throw new IllegalStateException(s.status);
            ui.movieKey("Play");
            return 8;
        }
        if(stage==8&&t>26){
            if(s.time<dev.vclip.edit.Cut.SECOND)throw new IllegalStateException("Preview did not advance · "+s.status);
            Screenshot.grab(mc.gameDirectory,"editor-"+System.currentTimeMillis()+".png",mc.getMainRenderTarget(),1,
                msg->System.out.println("VCLIP_UI "+msg.getString()));
            s.player.stop();
            var lib=ui.engine.library;
            s.export.start(s.tools,lib.media,s.cut(),s.cut().output(),lib.exports(ui.engine.settings()),
                "EditorTrial",p->System.out.println("VCLIP_EXPORTED "+p));
            return 9;
        }
        if(stage==9&&!s.export.running){
            if(s.export.progress!=1)throw new IllegalStateException(s.export.status);
            mc.setScreen(null);
            return 10;
        }
        return stage;
    }
}
