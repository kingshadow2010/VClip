package dev.vclip.edit;

import com.google.gson.Gson;
import dev.vclip.storage.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

/** All project names are local leaf names. Serialized paths only identify existing library records. */
public record Projects(Path folder) {
    private static final Gson JSON=new Gson();
    public static final String RECOVERY="Auto recovery";
    public static String validate(String name){
        if(name==null||!name.matches("[\\p{L}0-9_-][\\p{L}0-9 _-]{0,62}")||!name.equals(name.strip())
                ||name.matches("(?i)CON|PRN|AUX|NUL|COM[0-9]|LPT[0-9]"))
            throw new IllegalArgumentException("Use 1–63 letters, numbers, spaces, _ or -");
        return name;
    }
    private Path path(String name){return folder.resolve(validate(name)+".vclip");}
    public List<String> recent()throws IOException{
        if(Files.notExists(folder))return List.of();
        try(var files=Files.list(folder)){
            return files.filter(p->Files.isRegularFile(p,NOFOLLOW_LINKS)&&p.toString().endsWith(".vclip"))
                .sorted(Comparator.comparingLong((Path p)->p.toFile().lastModified()).reversed())
                .map(p->p.getFileName().toString().replaceFirst("[.]vclip$","")).toList();
        }
    }
    public Projects photos(){return new Projects(folder.resolve("photos"));}
    public Projects transitions(){return new Projects(folder.resolve("transitions"));}
    public record Transition(int entrance,int exit,int inMs,int outMs){
        public Transition{
            if(entrance<0||entrance>Cut.Param.ENTRANCE.max||exit<0||exit>Cut.Param.EXIT.max
                    ||inMs<0||inMs>Cut.Param.FADE_IN.max||outMs<0||outMs>Cut.Param.FADE_OUT.max||inMs+outMs==0)
                throw new IllegalArgumentException("Set an entry or exit duration");
        }
        public static Transition of(Cut.Part p){
            return new Transition(p.value(Cut.Param.ENTRANCE),p.value(Cut.Param.EXIT),
                    p.value(Cut.Param.FADE_IN),p.value(Cut.Param.FADE_OUT));
        }
        public Cut.Part apply(Cut.Part p){
            return p.adjust(Cut.Param.ENTRANCE,entrance).adjust(Cut.Param.EXIT,exit)
                    .adjust(Cut.Param.FADE_IN,inMs).adjust(Cut.Param.FADE_OUT,outMs);
        }
    }
    public void saveTransition(String name,Cut.Part p)throws IOException{
        transitions().writeJson(name,Transition.of(p),false,1024);
    }
    public Transition loadTransition(String name)throws IOException{
        return transitions().read(name,Transition.class,1024);
    }
    public Cut read(String name)throws IOException{return read(name,Cut.class,4194304);}
    public dev.vclip.media.PhotoProject readPhoto(String name)throws IOException{
        return photos().read(name,dev.vclip.media.PhotoProject.class,4194304);
    }
    private <T> T read(String name,Class<T> type,int max)throws IOException{
        Path file=path(name);
        if(!Files.isRegularFile(file,NOFOLLOW_LINKS)||Files.size(file)>max)throw new IOException("Invalid project file");
        try(var reader=Files.newBufferedReader(file)){
            return Objects.requireNonNull(JSON.fromJson(reader,type));
        }catch(RuntimeException bad){throw new IOException("Invalid or newer VClip project",bad);}
    }
    public void write(String name,Cut cut,boolean replace)throws IOException{
        writeJson(name,cut,replace,4194304);
    }
    public void writePhoto(String name,dev.vclip.media.PhotoProject photo,boolean replace)throws IOException{
        photos().writeJson(name,photo,replace,4194304);
    }
    public void clearRecovery(String name)throws IOException{
        if(!name.matches("Recovery [a-f0-9-]{36}"))throw new IllegalArgumentException("Invalid recovery name");
        Files.deleteIfExists(path(name));
    }
    private void writeJson(String name,Object cut,boolean replace,int max)throws IOException{
        Path file=path(name);
        Files.createDirectories(folder);
        Path temp=Files.createTempFile(folder,".project-", ".part");
        try{
            Files.writeString(temp,JSON.toJson(cut));
            if(Files.size(temp)>max)throw new IOException("Project is too large to reopen safely");
            if(!replace)Files.move(temp,file);
            else{
                try{Files.move(temp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
                catch(AtomicMoveNotSupportedException e){Files.move(temp,file,StandardCopyOption.REPLACE_EXISTING);}
            }
        }finally{Files.deleteIfExists(temp);}
    }
    public static Map<Cut.Source,Path> resolve(Cut cut,List<Storage.Entry> entries)throws IOException{
        return resolve(cut,entries,-1,()->false);
    }
    static Map<Cut.Source,Path> resolve(Cut cut,List<Storage.Entry> entries,long frame,
                                        java.util.function.BooleanSupplier cancelled)throws IOException{
        Map<Cut.Source,Path> sources=new HashMap<>();
        var byPath=new HashMap<String,Storage.Entry>();
        List<Cut.Part> parts=cut.parts();
        // Playback and export still verify the entire project. A paused seek reads
        // only the visible layers and never decodes unrelated stills or LUTs.
        if(frame>=0){
            var visible=new ArrayList<Cut.Part>();
            for(var p:parts){
                if(cancelled.getAsBoolean())throw new InterruptedIOException();
                if(!Span.visibleAt(cut,p,frame))continue;
                visible.add(p);
                if(p.source().title()==null)byPath.put(p.source().path(),null);
            }
            parts=visible;
        }
        if(frame<0||!byPath.isEmpty()){
            for(var item:entries){
                if(cancelled.getAsBoolean())throw new InterruptedIOException();
                String path=item.path().toString();
                if(frame<0||byPath.containsKey(path))byPath.put(path,item);
            }
        }
        var verified=new HashSet<Luts.Look>();
        for(var p:parts){
            if(cancelled.getAsBoolean())throw new InterruptedIOException();
            if(p.look()!=null&&verified.add(p.look()))Luts.verify(p.look());
            var s=p.source();
            if(s.title()!=null||sources.containsKey(s))continue;
            var e=byPath.get(s.path());
            if(e==null||e.bytes()!=s.bytes()||e.modified()!=s.modified())
                throw new IOException("Missing or changed media · "+s.path());
            if(!Catalog.inspect(e.path()).equals(e))throw new IOException("Media changed · "+e.name());
            if(Catalog.still(e.path())){
                if(s.audio()||s.duration()!=5*Cut.SECOND)throw new IOException("Invalid still image timing");
                dev.vclip.media.Pictures.read(e.path(),64);
            }
            sources.put(s,e.path().toAbsolutePath());
        }
        return Map.copyOf(sources);
    }
}
