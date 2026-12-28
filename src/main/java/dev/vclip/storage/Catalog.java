package dev.vclip.storage;

import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.io.IOException;
import java.util.*;
import static java.nio.file.LinkOption.NOFOLLOW_LINKS;
import static dev.vclip.storage.Storage.Entry;

/** Keep non-replay assets out of the replay receipt and retention machinery. */
public final class Catalog {
    private Catalog(){}
    public static boolean still(Path file){
        String s=file.getFileName().toString().toLowerCase(Locale.ROOT);
        return s.endsWith(".png")||s.endsWith(".jpg")||s.endsWith(".jpeg");
    }
    public static Entry inspect(Path p) throws IOException{
        if(!still(p)&&dev.vclip.edit.SoundFiles.format(p.toString()).isEmpty())return Storage.inspect(p);
        var a=Files.readAttributes(p,BasicFileAttributes.class,NOFOLLOW_LINKS);
        if(!a.isRegularFile())throw new IOException("Choose a regular local file");
        return new Entry(p,a.size(),a.creationTime().toMillis(),a.lastModifiedTime().toMillis());
    }
    public static List<Entry> collect(List<Entry> clips,Path shots,Path exports) throws IOException {
        var files=new HashMap<Path,Entry>();
        for(Entry e:clips)files.put(e.path(),e);
        for(Path dir:new LinkedHashSet<>(List.of(shots,exports))){
            if(Files.notExists(dir))continue;
            try(var entries=Files.newDirectoryStream(dir)){
                for(Path p:entries){
                    if(!Files.isRegularFile(p,NOFOLLOW_LINKS)||files.containsKey(p))continue;
                    if(!still(p)&&!(dir.equals(exports)&&p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".mp4")))continue;
                    try{files.put(p,inspect(p));}
                    catch(NoSuchFileException removed){ /* concurrent rename */ }
                }
            }
        }
        return files.values().stream().sorted(Comparator.comparingLong(Entry::created).reversed()).toList();
    }
    public static List<Entry> search(List<Entry> files,String query,String order,String kind,Path exports){
        String needle=query.toLowerCase(Locale.ROOT);
        Comparator<Entry> by=order.startsWith("Newest")||order.startsWith("Oldest")
                ?Comparator.comparingLong(Entry::created):Comparator.comparingLong(Entry::bytes);
        if(order.startsWith("Newest")||order.startsWith("Largest"))by=by.reversed();
        return files.stream().filter(e->e.name().toLowerCase(Locale.ROOT).contains(needle))
                .filter(e->switch(kind){
                    case "Images"->still(e.path());
                    case "Videos"->!still(e.path());
                    case "Exports"->exports.equals(e.path().getParent());
                    default->true;
                }).sorted(by).toList();
    }
    private static void verify(Entry file,List<Path> roots)throws IOException{
        if(!roots.contains(file.path().getParent())||!file.equals(inspect(file.path())))
            throw new IOException("Media changed · refresh the library");
    }
    public static void delete(List<Entry> files,List<Path> roots)throws IOException{
        synchronized(Storage.class){
            for(Entry e:files)verify(e,roots);
            for(Entry e:files){
                if(still(e.path()))Files.delete(e.path());
                else Storage.delete(e.path().getParent(),e);
            }
        }
    }
    public static void rename(Entry file,String stem,List<Path> roots)throws IOException{
        if(stem.isBlank()||stem.length()>128||!stem.matches("[\\p{L}\\p{N} _().-]+")||stem.startsWith("."))
            throw new IOException("Choose a simple filename, without the extension");
        synchronized(Storage.class){
            verify(file,roots);
            Path next=file.path().resolveSibling(stem+file.name().substring(file.name().lastIndexOf('.')));
            if(next.equals(file.path()))return;
            boolean owned=!still(file.path())&&file.owned();
            Files.move(file.path(),next);
            // Manual organization opts the clip out of automatic cleanup.
            if(owned)Files.deleteIfExists(file.receipt());
        }
    }
}
