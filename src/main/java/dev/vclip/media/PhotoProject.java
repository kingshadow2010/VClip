package dev.vclip.media;

import dev.vclip.storage.*;
import java.io.IOException;
import java.util.*;
import static dev.vclip.media.Photo.*;

/** A recipe references only previously indexed local media, including every overlay. */
public record PhotoProject(int version,Asset original,List<Asset> overlays,List<Edit> edits) {
    public record Asset(String path,long size,long modified) {
        static Asset from(Storage.Entry file){
            return new Asset(file.path().toString(),file.bytes(),file.modified());
        }
        Storage.Entry resolve(List<Storage.Entry> media)throws IOException{
            var file=find(media,path);
            if(!equals(from(file))||!file.equals(Catalog.inspect(file.path())))
                throw new IOException("Image changed · "+file.name());
            return file;
        }
    }
    public PhotoProject {
        Objects.requireNonNull(original);
        overlays=List.copyOf(overlays);
        edits=List.copyOf(edits);
        if(version!=1||edits.size()>128||overlays.size()>128)throw new IllegalArgumentException("Invalid photo project");
        int count=0;
        for(var e:edits){
            var points=e.points();
            count+=points.size();
            if(e.font()==null||e.font().length()>256||e.text()==null||e.text().length()>4096||
                    points.size()>4096||count>62000||!Double.isFinite(e.amount()))
                throw new IllegalArgumentException("Image edit exceeds project limits");
            for(var p:points)if(!(p.x()>=0&&p.x()<=1&&p.y()>=0&&p.y()<=1))
                throw new IllegalArgumentException("Point outside image");
            boolean valid=switch(e.tool()){
                case RESIZE -> e.amount()>=1&&e.amount()<=8192;
                case CROP -> points.size()>=2;
                case DRAW,HIGHLIGHT,ERASE,BOX,ELLIPSE,ARROW,TEXT,BLUR_AREA,OVERLAY ->
                    !points.isEmpty()&&e.amount()>=1&&e.amount()<=240
                    &&(e.tool()!=Tool.TEXT||e.text().length()<=160)
                    &&(e.tool()!=Tool.OVERLAY||overlays.stream().anyMatch(a->a.path().equals(e.text())));
                default -> Math.abs(e.amount())<=1;
            };
            if(!valid)throw new IllegalArgumentException("Invalid "+e.tool()+" operation");
        }
    }
    private static Storage.Entry find(List<Storage.Entry> files,String path)throws IOException{
        for(var e:files)if(e.path().toString().equals(path)&&Catalog.still(e.path()))return e;
        throw new IOException("Missing image · "+path);
    }
    public static PhotoProject capture(Storage.Entry original,List<Edit> edits,List<Storage.Entry> media)throws IOException{
        var extra=new LinkedHashSet<Asset>();
        for(var e:edits)if(e.tool()==Tool.OVERLAY)extra.add(Asset.from(find(media,e.text())));
        var result=new PhotoProject(1,Asset.from(original),List.copyOf(extra),edits);
        result.resolve(media);
        return result;
    }
    public Storage.Entry resolve(List<Storage.Entry> media)throws IOException{
        for(var image:overlays)image.resolve(media);
        return original.resolve(media);
    }
}
