package dev.vclip.media;

import javax.imageio.*;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;

/** Pixel bounds are checked before decompressing user files. Only PNG and JPEG are accepted. */
public final class Pictures {
    private Pictures() {}
    public record Decoded(BufferedImage pixels,int width,int height) {}
    public static void check(int width,int height) throws IOException {
        if(width<1 || height<1 || width>8192 || height>8192 || (long)width*height>16_777_216)
            throw new IOException("Image exceeds 16 megapixels or 8192 pixels on one side");
    }
    public static Decoded read(Path file,int limit) throws IOException {
        if(!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)||Files.size(file)>128L<<20)
            throw new IOException("Choose a local PNG or JPEG up to 128 MiB");
        try(var stream=Files.newInputStream(file,LinkOption.NOFOLLOW_LINKS);
            var in=new MemoryCacheImageInputStream(stream)){
            var readers=ImageIO.getImageReaders(in);
            if(!readers.hasNext())throw new IOException("Unreadable picture");
            var reader=readers.next();
            try{
                String type=reader.getFormatName();
                if(!type.equalsIgnoreCase("png")&&!type.equalsIgnoreCase("jpeg"))throw new IOException("Expected PNG or JPEG");
                reader.setInput(in,true,true);
                int w=reader.getWidth(0), h=reader.getHeight(0);
                check(w,h);
                var options=reader.getDefaultReadParam();
                int sample=Math.max(1,Math.max(w,h)/limit);
                options.setSourceSubsampling(sample,sample,0,0);
                return new Decoded(fit(reader.read(0,options),limit),w,h);
            }finally{reader.dispose();}
        }
    }
    public static BufferedImage fit(BufferedImage image,int edge){
        if(edge==0||Math.max(image.getWidth(),image.getHeight())<=edge)return image;
        double factor=edge/(double)Math.max(image.getWidth(),image.getHeight());
        return scale(image,Math.max(1,(int)Math.round(image.getWidth()*factor)),
                Math.max(1,(int)Math.round(image.getHeight()*factor)),image.getColorModel().hasAlpha());
    }
    public static BufferedImage scale(BufferedImage image,int w,int h,boolean alpha){
        var out=new BufferedImage(w,h,alpha?BufferedImage.TYPE_INT_ARGB:BufferedImage.TYPE_INT_RGB);
        var g=out.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.drawImage(image,0,0,w,h,null);
        } finally {g.dispose();}
        return out;
    }
    public static Path save(BufferedImage image,Path folder,String base,int jpeg) throws IOException {
        check(image.getWidth(),image.getHeight());
        Files.createDirectories(folder);
        Path temp=Files.createTempFile(folder,".still-", ".part");
        try {
            if(jpeg==0) {
                if(!ImageIO.write(image,"png",temp.toFile()))throw new IOException("PNG writer unavailable");
            }else{
                var writer=ImageIO.getImageWritersByFormatName("jpeg").next();
                try(var out=ImageIO.createImageOutputStream(temp.toFile())){
                    var params=writer.getDefaultWriteParam();
                    params.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                    params.setCompressionQuality(jpeg/100f);
                    writer.setOutput(out);
                    if(image.getColorModel().hasAlpha())image=scale(image,image.getWidth(),image.getHeight(),false);
                    writer.write(null,new IIOImage(image,null,null),params);
                }finally{writer.dispose();}
            }
            return publish(temp,base,jpeg==0?".png":".jpg");
        } finally { Files.deleteIfExists(temp); }
    }
    public static synchronized Path publish(Path temp,String base,String ext) throws IOException {
        if(base.isBlank() || base.matches("(?s).*[\\\\/:*?\"<>|\\p{Cntrl}].*") || !ext.matches("[.][a-z0-9]+"))
            throw new IOException("Invalid output name");
        if(Files.size(temp)==0)throw new IOException("Empty output");
        for(int i=0;i<10000;i++){
            Path file=temp.resolveSibling(base+(i==0?"":" ("+i+")")+ext);
            try{return Files.move(temp,file);}
            catch(FileAlreadyExistsException taken){ /* preserve earlier exports */ }
        }
        throw new IOException("Too many files of the same name");
    }
}
