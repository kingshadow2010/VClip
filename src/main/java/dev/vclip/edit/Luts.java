package dev.vclip.edit;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

/** Normalize local .cube files before handing a fixed, relative ASCII path to FFmpeg. */
public final class Luts {
    private Luts(){}
    public static final Path ROOT=Path.of("vclip","luts");
    private static final int LIMIT=2*1024*1024;
    public record Look(String id,String name){
        public Look{
            if(id==null||!id.matches("[a-f0-9]{64}")||name==null||!name.matches("[A-Za-z0-9 _.-]{1,64}"))
                throw new IllegalArgumentException("Invalid LUT reference");
        }
        public String label(){return name+"  /  "+id.substring(0,8);}
        Path path(){return ROOT.resolve(id+".cube");}
        String filter(){return "lut3d=file=vclip/luts/"+id+".cube:interp=tetrahedral";}
    }
    public static Path inbox()throws IOException{
        for(var dir:List.of(ROOT.getParent(),ROOT,ROOT.resolve("inbox"))){
            if(!Files.exists(dir,NOFOLLOW_LINKS))Files.createDirectory(dir);
            if(!Files.isDirectory(dir,NOFOLLOW_LINKS))throw new IOException("Invalid LUT directory");
        }
        return ROOT.resolve("inbox");
    }
    private static byte[] read(Path file)throws IOException{
        if(!Files.isRegularFile(file,NOFOLLOW_LINKS)||Files.size(file)>LIMIT)
            throw new IOException("Select a regular .cube file up to 2 MiB");
        try(var in=Files.newInputStream(file,NOFOLLOW_LINKS)){
            var bytes=in.readNBytes(LIMIT+1);
            if(bytes.length>LIMIT)throw new IOException("LUT is too large");
            return bytes;
        }
    }
    private static String digest(byte[] data){
        try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));}
        catch(NoSuchAlgorithmException error){throw new IllegalStateException(error);}
    }
    public static void verify(Look look)throws IOException{
        inbox();
        if(!Files.isRegularFile(look.path(),NOFOLLOW_LINKS)||!digest(read(look.path())).equals(look.id))
            throw new IOException("Missing or changed LUT · "+look.name);
    }
    static byte[] normalize(String name,byte[] bytes)throws IOException{
        var out=new StringBuilder("# ").append(name).append('\n');
        int size=0,rows=0;
        try(var reader=new BufferedReader(new StringReader(new String(bytes,StandardCharsets.UTF_8)))){
            String line;
            while((line=reader.readLine())!=null){
                if(line.length()>1024)throw new IOException("Line too long in LUT");
                int comment=line.indexOf('#');
                line=(comment<0?line:line.substring(0,comment)).strip();
                if(line.isEmpty()||line.startsWith("TITLE "))continue;
                String[] columns=line.split("\\s+");
                if(columns[0].equals("LUT_3D_SIZE")&&columns.length==2&&size==0){
                    size=Integer.parseInt(columns[1]);
                    if(size<2||size>33)throw new IOException("Choose a 2–33 point 3D LUT");
                    out.append("LUT_3D_SIZE ").append(size).append('\n');
                }else if(columns[0].equals("DOMAIN_MIN")||columns[0].equals("DOMAIN_MAX")){
                    double expected=columns[0].endsWith("MIN")?0:1;
                    if(columns.length!=4||rows>0)throw new IOException("Invalid LUT domain");
                    for(int i=1;i<=3;i++)if(Double.parseDouble(columns[i])!=expected)
                        throw new IOException("Only a 0–1 input domain is supported");
                }else{
                    if(columns.length!=3||size==0||++rows>size*size*size)throw new IOException("Invalid 3D LUT data");
                    for(int i=0;i<3;i++){
                        float v=Float.parseFloat(columns[i]);
                        if(!Float.isFinite(v)||Math.abs(v)>16)throw new IOException("Invalid LUT sample");
                        out.append(v).append(i==2?'\n':' ');
                    }
                }
            }
        }catch(NumberFormatException ex){throw new IOException("Invalid LUT number",ex);}
        if(size==0||rows!=size*size*size)throw new IOException("Incomplete 3D LUT");
        return out.toString().getBytes(StandardCharsets.US_ASCII);
    }
    public static Look install(Path source)throws IOException{
        if(!inbox().equals(source.getParent())||!cube(source))throw new IOException("Choose a .cube file from the inbox");
        String name=source.getFileName().toString().replaceFirst("(?i)[.]cube$","").replaceAll("[^A-Za-z0-9 ._-]","_");
        if(name.isBlank())name="Untitled";
        name=name.substring(0,Math.min(64,name.length()));
        byte[] normalized=normalize(name,read(source));
        var look=new Look(digest(normalized),name);
        if(!Files.exists(look.path(),NOFOLLOW_LINKS)){
            Path temp=Files.createTempFile(ROOT,".import-",".part");
            try{Files.write(temp,normalized);Files.move(temp,look.path());}
            finally{Files.deleteIfExists(temp);}
        }
        verify(look);
        return look;
    }
    private static boolean cube(Path p){
        return Files.isRegularFile(p,NOFOLLOW_LINKS)&&p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".cube");
    }
    public static List<Path> imports()throws IOException{
        try(var items=Files.list(inbox())){return items.filter(Luts::cube).limit(256).sorted().toList();}
    }
    public static List<Look> library()throws IOException{
        inbox();
        var result=new ArrayList<Look>();
        try(var items=Files.list(ROOT)){
            for(var file:items.filter(Luts::cube).limit(256).toList()){
                String name=file.getFileName().toString();
                if(!name.matches("[a-f0-9]{64}[.]cube"))continue;
                try(var in=Files.newInputStream(file,NOFOLLOW_LINKS)){
                    String header=new String(in.readNBytes(68),StandardCharsets.US_ASCII).split("\n",2)[0];
                    if(header.matches("# [A-Za-z0-9 _.-]{1,64}"))
                        result.add(new Look(name.substring(0,64),header.substring(2)));
                }
            }
        }
        return result.stream().sorted(Comparator.comparing(Look::label)).toList();
    }
}
