package dev.vclip.keybind;

import dev.vclip.ReplayEngine;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.*;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;

/** Registration has exactly one owner. Minecraft owns assigned keys and persistence. */
public final class Keys {
    private static Keys instance;
    public static synchronized Keys register() {
        if (instance==null) instance=new Keys();
        return instance;
    }
    private final KeyMapping.Category category=KeyMapping.Category.register(Identifier.fromNamespaceAndPath("vclip","controls"));
    public final KeyMapping save=bind("save",GLFW.GLFW_KEY_F8);
    public final KeyMapping shot=bind("screenshot",GLFW.GLFW_KEY_F9);
    public final KeyMapping toggle=bind("toggle",GLFW.GLFW_KEY_UNKNOWN);
    public final KeyMapping open=bind("open",GLFW.GLFW_KEY_F7);
    public final KeyMapping cancel=bind("cancel",GLFW.GLFW_KEY_UNKNOWN);
    private Keys() {}
    private KeyMapping bind(String name,int code){
        return KeyBindingHelper.registerKeyBinding(new KeyMapping("key.vclip."+name,code,category));
    }
    public static boolean conflict(Minecraft mc,KeyMapping selected) {
        if (!selected.isUnbound())
            for (KeyMapping key:mc.options.keyMappings) if(key!=selected && key.same(selected)) return true;
        return false;
    }
    private boolean pressed(Minecraft mc,KeyMapping key, ReplayEngine engine) {
        boolean clicked=false;
        while(key.consumeClick()) clicked=true;
        if (!clicked || mc.screen!=null || key.isUnbound()) return false;
        if(conflict(mc,key)){
            engine.notice("Key conflict · change "+key.getTranslatedKeyMessage().getString()+" in Controls");
            return false;
        }
        return true;
    }
    public void tick(Minecraft mc,ReplayEngine engine,Runnable show){
        if(pressed(mc,shot,engine)) dev.vclip.capture.StillCapture.take(mc,engine);
        if(pressed(mc,save,engine)) engine.save();
        if(pressed(mc,toggle,engine)){
            var next=engine.settings().copy();
            next.recordingEnabled=!next.recordingEnabled;
            engine.apply(next);
        }
        if(pressed(mc,cancel,engine)) engine.cancel();
        if(pressed(mc,open,engine)) show.run();
    }
}
