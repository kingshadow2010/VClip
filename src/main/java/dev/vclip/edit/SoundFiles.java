package dev.vclip.edit;

import dev.vclip.encoder.*;
import dev.vclip.storage.*;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;

/** Only explicitly indexed regular files from the project audio folder may enter a graph. */
public final class SoundFiles {
    private SoundFiles(){}
    public static String format(String name){
        return switch(name.substring(name.lastIndexOf('.')+1).toLowerCase(Locale.ROOT)){
            case "wav"->"wav";case "mp3"->"mp3";case "flac"->"flac";case "m4a"->"mov";
            default->"";
        };
    }
    static String demux(Path path){
        String format=format(path.toString());
        return format.isEmpty()?"mov":format;
    }
    public static List<Storage.Entry> list(Path dir)throws IOException{
        if(Files.notExists(dir))return List.of();
        var entries=new ArrayList<Storage.Entry>();
        try(var files=Files.newDirectoryStream(dir)){
            for(var path:files)if(!format(path.toString()).isEmpty()&&Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS))
                entries.add(Catalog.inspect(path));
        }
        entries.sort(Comparator.comparingLong(Storage.Entry::created).reversed());
        return List.copyOf(entries);
    }
    public static Cut.Source probe(Tools tools,Storage.Entry file)throws IOException,InterruptedException{
        String format=format(file.name());
        if(format.isEmpty()||!Catalog.inspect(file.path()).equals(file))throw new IOException("Audio file changed");
        String data=Processes.run(List.of(tools.ffprobe(),"-v","error","-protocol_whitelist","file",
                "-f",format,"-select_streams","a:0","-show_entries","stream=codec_type:format=duration",
                "-of","default=nw=1:nk=1",file.path().toAbsolutePath().toString()),15);
        var values=data.strip().lines().toArray(String[]::new);
        if(values.length!=2||!values[0].equals("audio"))throw new IOException("Missing audio or duration");
        long duration=Math.round(Double.parseDouble(values[1])*Cut.SECOND);
        return new Cut.Source(file.path().toString(),file.modified(),file.bytes(),duration,true);
    }
}
