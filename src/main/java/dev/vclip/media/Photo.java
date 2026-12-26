package dev.vclip.media;

import java.awt.*;
import java.awt.geom.*;
import java.awt.image.*;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/** Operations are in normalized canvas coordinates. Preview and export replay the same edits. */
public final class Photo {
    private Photo(){}
    public enum Tool {
        CROP,RESIZE,ROTATE,FLIP_HORIZONTAL,FLIP_VERTICAL,
        BRIGHTNESS,CONTRAST,SATURATION,EXPOSURE,WARMTH,TINT,SHARPEN,BLUR,VIGNETTE,GRAYSCALE,
        DRAW,HIGHLIGHT,ERASE,BOX,ELLIPSE,ARROW,TEXT,BLUR_AREA,OVERLAY
    }
    public record Point(double x,double y){}
    public record Edit(Tool tool,double amount,int rgb,String text,String font,List<Point> points){
        public Edit{points=List.copyOf(points);}
        public static Edit effect(Tool tool,double amount){
            return new Edit(tool,amount,0,"","",List.of());
        }
    }
    public static boolean artwork(Edit edit){
        return switch(edit.tool()){
            case TEXT,DRAW,HIGHLIGHT,ELLIPSE,BOX,ARROW,OVERLAY -> true;
            default -> false;
        };
    }
    /** Reuse the exact crop/transform history while omitting the background and its corrections. */
    public static Pictures.Decoded graphics(Pictures.Decoded source,List<Edit> edits)throws IOException,InterruptedException{
        var canvas=new BufferedImage(source.width(),source.height(),BufferedImage.TYPE_INT_ARGB);
        var layers=edits.stream().filter(e->artwork(e)||switch(e.tool()){
            case ERASE,ROTATE,FLIP_HORIZONTAL,FLIP_VERTICAL,CROP,RESIZE -> true;
            default -> false;
        }).toList();
        return render(new Pictures.Decoded(canvas,canvas.getWidth(),canvas.getHeight()),layers,8192);
    }
    public static Pictures.Decoded render(Pictures.Decoded source,List<Edit> edits,int limit)throws IOException,InterruptedException{
        BufferedImage image=source.pixels();
        int width=source.width(),height=source.height();
        BufferedImage paint=null;
        for(Edit edit:edits){
            if(Thread.interrupted())throw new InterruptedException();
            int w=image.getWidth(),h=image.getHeight();
            double amount=edit.amount;
            switch(edit.tool){
                case DRAW,HIGHLIGHT,ERASE,BOX,ELLIPSE,ARROW,TEXT,BLUR_AREA,OVERLAY -> {
                    if(paint==null)paint=new BufferedImage(w,h,BufferedImage.TYPE_INT_ARGB);
                    annotate(paint,image,edit);
                    continue;
                }
                default -> {}
            }
            if(paint!=null){image=flatten(image,paint);paint=null;}
            switch(edit.tool){
                case ROTATE,FLIP_HORIZONTAL,FLIP_VERTICAL -> {
                    boolean rotate=edit.tool==Tool.ROTATE;
                    var output=new BufferedImage(rotate?h:w,rotate?w:h,BufferedImage.TYPE_INT_ARGB);
                    var g=output.createGraphics();
                    try{
                        if(rotate){
                            int tmp=height;height=width;width=tmp;
                            g.translate(h,0);g.rotate(Math.PI/2);
                        }else if(edit.tool==Tool.FLIP_HORIZONTAL){g.translate(w,0);g.scale(-1,1);}
                        else{g.translate(0,h);g.scale(1,-1);}
                        g.drawImage(image,0,0,null);
                    }finally{g.dispose();}
                    image=output;
                }
                case RESIZE -> {
                    height=Math.max(1,(int)Math.round(amount*height/width));
                    width=(int)amount;
                    Pictures.check(width,height);
                    double scale=Math.min(1,limit/(double)Math.max(width,height));
                    image=Pictures.scale(image,Math.max(1,(int)Math.round(width*scale)),
                            Math.max(1,(int)Math.round(height*scale)),true);
                }
                case CROP -> {
                    var full=bounds(edit,width,height);
                    width=full.width;height=full.height;
                    var crop=bounds(edit,w,h);
                    image=image.getSubimage(crop.x,crop.y,crop.width,crop.height);
                }
                case BLUR,SHARPEN -> image=convolve(image,edit.tool==Tool.BLUR,(float)amount);
                default -> image=grade(image,edit.tool,amount);
            }
        }
        return new Pictures.Decoded(paint==null?image:flatten(image,paint),width,height);
    }
    private static BufferedImage flatten(BufferedImage image,BufferedImage layer){
        var copy=Pictures.scale(image,image.getWidth(),image.getHeight(),true);
        var g=copy.createGraphics();
        try{g.drawImage(layer,0,0,null);}finally{g.dispose();}
        return copy;
    }
    private static Rectangle bounds(Edit edit,int w,int h){
        var p=edit.points.getFirst();var q=edit.points.getLast();
        int x=Math.clamp(Math.round(Math.min(p.x,q.x)*w),0,w-1);
        int y=Math.clamp(Math.round(Math.min(p.y,q.y)*h),0,h-1);
        return new Rectangle(x,y,Math.clamp(Math.round(Math.max(p.x,q.x)*w)-x,1,w-x),
                Math.clamp(Math.round(Math.max(p.y,q.y)*h)-y,1,h-y));
    }
    private static BufferedImage convolve(BufferedImage src,boolean blur,float strength){
        int w=src.getWidth(),h=src.getHeight();
        var argb=Pictures.scale(src,w,h,true);
        float k=blur?strength/9:-strength/8;
        float[] weights={k,k,k,k,1-8*k,k,k,k,k};
        return new ConvolveOp(new Kernel(3,3,weights),ConvolveOp.EDGE_NO_OP,null).filter(argb,null);
    }
    private static int channel(double value){return Math.clamp(Math.round(value),0,255);}
    private static BufferedImage grade(BufferedImage image,Tool tool,double a)throws InterruptedException{
        int w=image.getWidth(),h=image.getHeight();
        var out=new BufferedImage(w,h,BufferedImage.TYPE_INT_ARGB);
        int[] row=new int[w];
        double gain=tool==Tool.EXPOSURE?Math.pow(2,a):1;
        for(int y=0;y<h;y++){
            if(Thread.interrupted())throw new InterruptedException();
            image.getRGB(0,y,w,1,row,0,w);
            double dy=(y+.5)*2/h-1;
            for(int x=0;x<w;x++){
                int px=row[x];
                double r=(px>>>16)&255,g=(px>>>8)&255,b=px&255;
                switch(tool){
                    case EXPOSURE -> {r*=gain;g*=gain;b*=gain;}
                    case BRIGHTNESS -> {r+=a*128;g+=a*128;b+=a*128;}
                    case CONTRAST -> {r+=(r-128)*a;g+=(g-128)*a;b+=(b-128)*a;}
                    case GRAYSCALE,SATURATION -> {
                        double l=r*.2126+g*.7152+b*.0722,s=tool==Tool.GRAYSCALE?-1:a;
                        r+=(r-l)*s;g+=(g-l)*s;b+=(b-l)*s;
                    }
                    case WARMTH -> {r+=64*a;b-=64*a;}
                    case TINT -> {r+=32*a;g-=48*a;b+=32*a;}
                    case VIGNETTE -> {
                        double dx=(x+.5)*2/w-1;
                        double k=1-a*(dx*dx+dy*dy)/2;r*=k;g*=k;b*=k;
                    }
                    default -> throw new IllegalArgumentException("Invalid adjustment");
                }
                row[x]=(px&0xff000000)|(channel(r)<<16)|(channel(g)<<8)|channel(b);
            }
            out.setRGB(0,y,w,1,row,0,w);
        }
        return out;
    }
    private static void annotate(BufferedImage layer,BufferedImage src,Edit edit)throws IOException{
        int w=layer.getWidth(),h=layer.getHeight();
        var r=bounds(edit,w,h);
        var a=edit.points.getFirst();var b=edit.points.getLast();
        int x=(int)(a.x*w),y=(int)(a.y*h),ex=(int)(b.x*w),ey=(int)(b.y*h);
        float size=Math.max(1,(float)(edit.amount*Math.max(w,h)/1280));
        var g=layer.createGraphics();
        try{
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.setColor(new Color(edit.rgb));
            g.setStroke(new BasicStroke(size,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
            switch(edit.tool){
                case BOX -> g.drawRect(r.x,r.y,r.width,r.height);
                case ELLIPSE -> g.drawOval(r.x,r.y,r.width,r.height);
                case ARROW -> {
                    g.drawLine(x,y,ex,ey);
                    double angle=Math.atan2(ey-y,ex-x);
                    for(double d:new double[]{-.55,.55})g.drawLine(ex,ey,ex-(int)(size*4*Math.cos(angle+d)),ey-(int)(size*4*Math.sin(angle+d)));
                }
                case TEXT -> {
                    Font font=new Font(edit.font,Font.BOLD,Math.max(1,(int)size));
                    Shape glyph=font.createGlyphVector(g.getFontRenderContext(),edit.text).getOutline(x,y);
                    g.setColor(new Color(0,0,0,170));g.translate(1,2);g.fill(glyph);g.translate(-1,-2);
                    g.setStroke(new BasicStroke(Math.max(1,size/12)));g.draw(glyph);
                    g.setColor(new Color(edit.rgb));g.fill(glyph);
                }
                case OVERLAY -> {
                    var img=Pictures.read(Path.of(edit.text),Math.max(r.width,r.height)).pixels();
                    g.drawImage(img,r.x,r.y,r.width,r.height,null);
                }
                case BLUR_AREA -> {
                    var area=src.getSubimage(r.x,r.y,r.width,r.height);
                    int s=Math.max(2,(int)size);
                    g.drawImage(Pictures.scale(area,Math.max(1,r.width/s),Math.max(1,r.height/s),true),r.x,r.y,r.width,r.height,null);
                }
                case DRAW,HIGHLIGHT,ERASE -> {
                    if(edit.tool==Tool.ERASE)g.setComposite(AlphaComposite.Clear);
                    if(edit.tool==Tool.HIGHLIGHT)g.setComposite(AlphaComposite.SrcOver.derive(.4f));
                    var path=new Path2D.Double();
                    path.moveTo(x,y);
                    for(Point pt:edit.points)path.lineTo(pt.x*w,pt.y*h);
                    g.draw(path);
                }
                default -> throw new IllegalArgumentException("Invalid drawing");
            }
        }finally{g.dispose();}
    }
}
