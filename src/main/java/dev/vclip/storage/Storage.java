package dev.vclip.storage;

import dev.vclip.config.Settings;
import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

/** Only exact, unchanged files with our creation receipt qualify for automatic removal. */
public final class Storage {
    private Storage() {}
    public record Entry(Path path, long bytes, long created, long modified) {
        public String name() { return path.getFileName().toString(); }
        private Path receipt() { return path.resolveSibling("."+name()+".vclip"); }
        private String identity() { return name()+"\n"+bytes+"\n"+created+"\n"+modified; }
        public boolean owned() throws IOException {
            return Files.isRegularFile(receipt(), NOFOLLOW_LINKS) && Files.size(receipt()) < 1024
                    && Files.readString(receipt()).equals(identity());
        }
    }
    public static Entry inspect(Path path) throws IOException {
        var attrs = Files.readAttributes(path, BasicFileAttributes.class, NOFOLLOW_LINKS);
        if (!attrs.isRegularFile() || !path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".mp4"))
            throw new IOException("Not a local MP4");
        return new Entry(path, attrs.size(), attrs.creationTime().toMillis(), attrs.lastModifiedTime().toMillis());
    }
    public static List<Entry> scan(Path folder) throws IOException {
        Files.createDirectories(folder);
        List<Entry> files = new ArrayList<>();
        try (var stream = Files.newDirectoryStream(folder)) {
            for (Path p : stream) if (Files.isRegularFile(p, NOFOLLOW_LINKS)
                    && p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".mp4")) {
                try { files.add(inspect(p)); }
                catch (NoSuchFileException removed) { /* Concurrent rename during refresh. */ }
            }
        }
        files.sort(Comparator.comparingLong(Entry::created).reversed());
        return List.copyOf(files);
    }
    public static synchronized void delete(Path folder, Entry clip) throws IOException {
        if (!clip.path.getParent().equals(folder) || !clip.equals(inspect(clip.path)))
            throw new IOException("Clip changed since the last refresh");
        boolean owned = clip.owned();
        Files.delete(clip.path);
        if (owned) Files.deleteIfExists(clip.receipt());
    }
    public static synchronized Entry publish(Path temp, Settings cfg, Path folder, LocalDateTime now) throws IOException {
        long size = Files.size(temp);
        if (size <= 0) throw new IOException("Empty video");
        long quota = cfg.maxStorageBytes;
        List<Entry> files = scan(folder);
        long total = files.stream().mapToLong(Entry::bytes).sum();
        List<Entry> remove = new ArrayList<>();
        long cutoff = System.currentTimeMillis() - cfg.retentionDays*86400000L;
        if (cfg.cleanup) {
            for (Entry e : files.reversed()) {
                if (((cfg.retentionDays > 0 && e.created < cutoff) || (quota > 0 && total+size > quota)) && e.owned()) {
                    total -= e.bytes;
                    remove.add(e);
                }
            }
        }
        if (quota > 0 && total+size > quota) throw new IOException("Storage limit reached. Increase the limit or free space.");
        String base = cfg.filename.strip().replace("{date}",now.toLocalDate().toString())
            .replace("{time}",now.format(DateTimeFormatter.ofPattern("HH-mm-ss")));
        for (int n = 0; n < 10000; n++) {
            Path output = folder.resolve(base+(n==0 ? "" : " ("+n+")")+".mp4");
            try { Files.move(temp,output); }
            catch (FileAlreadyExistsException e) { continue; }
            Entry clip = inspect(output);
            try {
                Files.writeString(clip.receipt(),clip.identity(),StandardOpenOption.CREATE_NEW);
                for (Entry old : remove) if (old.owned()) delete(folder,old);
            } catch (IOException e) {
                System.getLogger("VClip").log(System.Logger.Level.WARNING,"Clip saved but retention incomplete",e);
            }
            return clip;
        }
        throw new IOException("Too many duplicate filenames");
    }
}
