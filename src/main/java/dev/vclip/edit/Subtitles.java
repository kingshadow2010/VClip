package dev.vclip.edit;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;
import static dev.vclip.edit.Cut.*;

/** UTF-8 SubRip interchange. Cue times are relative to the sequence, with millisecond precision. */
public final class Subtitles {
    private static final Pattern TIME=Pattern.compile("(\\d{2}):([0-5]\\d):([0-5]\\d)[,.](\\d{3})");
    private static final long MS=SECOND/1000;
    private static long time(String value){
        var m=TIME.matcher(value.strip());
        if(!m.matches())throw new IllegalArgumentException("Expected HH:MM:SS,mmm");
        return (((Long.parseLong(m.group(1))*60+Long.parseLong(m.group(2)))*60+
                Long.parseLong(m.group(3)))*1000+Long.parseLong(m.group(4)))*MS;
    }
    private static String clock(long ticks){
        long t=(ticks+MS/2)/MS;
        return String.format(Locale.ROOT,"%02d:%02d:%02d,%03d",t/3600000,t/60000%60,t/1000%60,t%1000);
    }
    public static Cut read(Path file,Cut original,int lane)throws IOException{
        if(!video(lane)||!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)
                ||!file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".srt"))
            throw new IOException("Select an SRT file and a video track");
        byte[] bytes;
        try(var in=Files.newInputStream(file)){bytes=in.readNBytes(2_097_153);}
        if(bytes.length>2_097_152)throw new IOException("Subtitle file exceeds 2 MiB");
        String text=StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes))
                .toString().replace("\r","").replaceFirst("^\ufeff","").strip();
        var cues=new ArrayList<Part>();
        for(String block:text.split("\n[ \\t]*\n+")){
            var lines=block.strip().split("\n",3);
            if(lines.length!=3||!lines[0].matches("\\d+"))throw new IOException("Expected a numbered SRT cue");
            var pair=lines[1].split("-->");
            if(pair.length!=2)throw new IOException("Invalid time at cue "+lines[0]);
            long a=time(pair[0]),b=time(pair[1]);
            if(b<=a||b>LIMIT)throw new IOException("Invalid range at cue "+lines[0]);
            cues.add(new Part(Title.caption(lines[2]).source(),lane,a,0,b-a,Map.of()));
        }
        return original.replace(-1,cues.toArray(Part[]::new));
    }
    public static Path write(Path folder,Cut cut,int lane)throws IOException{
        var text=new StringBuilder();
        var cues=cut.parts().stream().filter(p->p.lane()==lane&&p.source().title()!=null)
                .sorted(Comparator.comparingLong(Part::start)).toList();
        int i=0;
        for(var p:cues){
            String words=p.source().title().text();
            if(words.matches("(?s).*\\n[ \\t]*\\n.*")||clock(p.start()).equals(clock(p.end())))
                throw new IOException("Check blank lines and sub-millisecond cue lengths");
            text.append(++i).append('\n').append(clock(p.start())).append(" --> ").append(clock(p.end()))
                    .append('\n').append(words).append("\n\n");
        }
        if(i==0)throw new IOException("No titles on this track");
        Files.createDirectories(folder);
        Path temp=Files.createTempFile(folder,".subtitles-",".tmp");
        try{
            Files.writeString(temp,text);
            return Files.move(temp,folder.resolve("Captions-"+System.currentTimeMillis()+".srt"));
        }finally{Files.deleteIfExists(temp);}
    }
}
