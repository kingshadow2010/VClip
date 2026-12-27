package dev.vclip.storage;

import java.nio.file.*;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class WorkspacePersistenceTest {
    @Test void dashboardAndFavoritesRoundTrip(@TempDir Path root) throws Exception {
        var file=root.resolve("config/vclip-workspace.properties");
        var clip=new Storage.Entry(root.resolve("a #1.mp4"),42,1,1);
        var prefs=Workspace.read(file).layout("Density").layout("Sky")
                .layout("Storage").layout("First Activity").star(List.of(clip),true);
        prefs.write(file);
        var saved=Workspace.read(file);
        assertEquals(prefs,saved);
        assertEquals(List.of("Activity","Recording health"),saved.widgets());
        assertTrue(saved.compact());
        assertTrue(saved.starred(clip));
        saved.layout("Activity").layout("Recording health").star(List.of(clip),false).write(file);
        assertTrue(Workspace.read(file).widgets().isEmpty());
        assertFalse(Workspace.read(file).starred(clip));
    }

    @Test void ignoresUnknownWidgetsAndColors(@TempDir Path root) throws Exception {
        var file=root.resolve("workspace.properties");
        Files.writeString(file,"accent=invalid\nwidgets=Storage,Unknown,Storage\n");
        assertEquals("Lime",Workspace.read(file).accent());
        assertEquals(List.of("Storage"),Workspace.read(file).widgets());
    }
}
