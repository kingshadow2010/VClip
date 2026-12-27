package dev.vclip.storage;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;

/** Immutable dashboard preferences. The Library worker owns all mutations and disk access. */
public record Workspace(boolean compact, String accent, List<String> widgets, Set<String> favorites) {
    public static final List<String> ALL=List.of("Recording health","Storage","Activity");
    public static final Map<String,Integer> COLORS=Map.of("Lime",0xbaf65a,"Mint",0x65ebc2,"Sky",0x78cfff,"Apricot",0xffb674);
    public static final Workspace DEFAULT=new Workspace(false,"Lime",ALL,Set.of());
    public Workspace {
        widgets=List.copyOf(widgets);
        favorites=Set.copyOf(favorites);
        if(!COLORS.containsKey(accent))accent="Lime";
    }
    public Workspace layout(String action){
        if(action.equals("Density"))return new Workspace(!compact,accent,widgets,favorites);
        if(COLORS.containsKey(action))return new Workspace(compact,action,widgets,favorites);
        var next=new ArrayList<>(widgets);
        for(var widget:ALL){
            if(action.equals(widget)&&!next.remove(widget))next.add(widget);
            if(action.equals("First "+widget)&&next.remove(widget))next.addFirst(widget);
        }
        return new Workspace(compact,accent,next,favorites);
    }
    public boolean starred(Storage.Entry e){return favorites.contains(e.path().toString());}
    Workspace star(Collection<Storage.Entry> entries,boolean add){
        var next=new HashSet<>(favorites);
        for(var e:entries){
            if(add)next.add(e.path().toString());
            else next.remove(e.path().toString());
        }
        return new Workspace(compact,accent,widgets,next);
    }
    static Workspace read(Path file)throws IOException{
        if(Files.notExists(file))return DEFAULT;
        var p=new Properties();
        try(var in=Files.newInputStream(file)){p.load(in);}
        var stars=new HashSet<String>();
        for(var key:p.stringPropertyNames())if(key.startsWith("star."))stars.add(p.getProperty(key));
        var widgets=Arrays.stream(p.getProperty("widgets",String.join(",",ALL)).split(","))
                .filter(ALL::contains).distinct().toList();
        return new Workspace(Boolean.parseBoolean(p.getProperty("compact")),p.getProperty("accent","Lime"),widgets,stars);
    }
    void write(Path file)throws IOException{
        Files.createDirectories(file.getParent());
        var p=new Properties();
        p.setProperty("compact",""+compact);
        p.setProperty("accent",accent);
        p.setProperty("widgets",String.join(",",widgets));
        int i=0;
        for(var path:favorites)p.setProperty("star."+i++,path);
        Path temp=Files.createTempFile(file.getParent(),"workspace-", ".part");
        try{
            try(var out=Files.newOutputStream(temp)){p.store(out,"VClip Studio");}
            try{Files.move(temp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
            catch(AtomicMoveNotSupportedException e){Files.move(temp,file,StandardCopyOption.REPLACE_EXISTING);}
        }finally{Files.deleteIfExists(temp);}
    }
}
