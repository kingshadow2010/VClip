package dev.vclip.edit;

import dev.vclip.config.Settings;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class EditorSettingsTest {
    @Test void oldConfigurationGetsValidatedDefaults(){
        var original=Settings.JSON.fromJson("{}",Settings.class).validate();
        var draft=original.copy();
        draft.previewEdge=320;
        draft.editorHardware=false;
        draft.editorThreads=4;
        draft.recordEditor=false;
        draft.previewRate=12;
        assertEquals(original.captureKey(),draft.validate().captureKey());
        var saved=draft.copy();
        assertFalse(saved.recordEditor);
        assertEquals(320,saved.previewEdge);
        assertEquals(640,original.previewEdge);
        assertEquals(4,saved.editorThreads);
        assertEquals(12,saved.previewRate);
        assertFalse(saved.editorHardware);
    }
    @Test void bounds(){
        var draft=new Settings();
        draft.previewEdge=721;
        assertThrows(IllegalArgumentException.class,draft::validate);
        draft.previewEdge=720;
        draft.proxyMiB=0;
        assertThrows(IllegalArgumentException.class,draft::validate);
        draft.proxyMiB=512;
        draft.editorThreads=999;
        assertThrows(IllegalArgumentException.class,draft::validate);
    }
}
