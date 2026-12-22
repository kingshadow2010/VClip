package dev.vclip.config;

import com.google.gson.*;
import java.io.IOException;
import java.nio.file.*;
import java.util.List;
import static java.nio.file.StandardCopyOption.*;

public final class ConfigStore {
    public final Path file, transfer;
    private final List<Path> legacy;

    public ConfigStore(Path game, Path home) {
        file = game.resolve("config/vclip.json");
        transfer = file.resolveSibling("vclip-transfer.json");
        legacy = List.of(file.resolveSibling("clipx/config.json"), file.resolveSibling("clipx.json"),
                home.resolve("config/clipx/config.json"));
    }

    public Settings load() throws IOException {
        if (Files.exists(file)) return read(file);
        for (Path old : legacy) {
            if (Files.isRegularFile(old)) {
                Settings migrated = read(old);
                write(file, migrated);
                return migrated;
            }
        }
        Settings initial = new Settings();
        write(file, initial);
        return initial;
    }

    public static Settings read(Path source) throws IOException {
        if (Files.size(source) > 65536) throw new IOException("Settings file exceeds 64 KiB");
        JsonObject obj = JsonParser.parseString(Files.readString(source)).getAsJsonObject();
        int version = obj.has("version") ? obj.get("version").getAsInt() : 1;
        if (version == 1) {
            // Never start recording a microphone or deleting files on migration.
            obj.addProperty("audioMode", "off");
            obj.addProperty("cleanup", false);
            obj.addProperty("version", Settings.VERSION);
            if (obj.has("encoderType") && obj.get("encoderType").getAsString().equalsIgnoreCase("automatic"))
                obj.addProperty("encoderType", "auto");
            if (obj.has("fps")) {
                int fps = obj.get("fps").getAsInt();
                obj.addProperty("fps", fps >= 60 ? 60 : fps >= 48 ? 48 : fps >= 30 ? 30 : 24);
            }
            Settings migrated = Settings.JSON.fromJson(obj, Settings.class);
            migrated.memoryMiB = Math.max(migrated.memoryMiB, (int)(migrated.fixedBytes()/1048576)+32);
            return migrated.validate();
        }
        // Legacy game inputs could point to a microphone. Require a new source selection.
        if (obj.has("audioMode") && ("game".equalsIgnoreCase(obj.get("audioMode").getAsString())
                || "both".equalsIgnoreCase(obj.get("audioMode").getAsString()))) obj.addProperty("audioMode","off");
        return Settings.JSON.fromJson(obj, Settings.class).validate();
    }

    /** Serialize on the control worker. Keep the last file, even when it failed validation. */
    public static void write(Path path, Settings value) throws IOException {
        value.validate();
        Files.createDirectories(path.getParent());
        Path temp = Files.createTempFile(path.getParent(), ".vclip-config-", ".tmp");
        try {
            Files.writeString(temp, Settings.JSON.toJson(value));
            if (Files.exists(path)) {
                Path backup = path.resolveSibling(path.getFileName() + ".bak");
                if (!Files.exists(backup)) Files.copy(path, backup);
            }
            try { Files.move(temp, path, ATOMIC_MOVE, REPLACE_EXISTING); }
            catch (AtomicMoveNotSupportedException e) { Files.move(temp, path, REPLACE_EXISTING); }
        } finally { Files.deleteIfExists(temp); }
    }
}
