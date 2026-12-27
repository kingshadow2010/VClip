package dev.vclip.gui;

import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.util.Random;
import static dev.vclip.gui.Canvas.*;

/** A small, deterministic block landscape. Share only the last finished, immutable raster. */
final class Skyline {
    private record Layer(int color,BufferedImage image){}
    private static volatile Layer cached;
    private BufferedImage sky;
    private int palette;

    void paint(Studio ui,int x,int y,int width,int height){
        var g=ui.g;
        var tx=g.getTransform();
        int w=(int)Math.round(width*tx.getScaleX()),h=(int)Math.round(height*tx.getScaleY());
        if(w<=0||h<=0)return;
        var layer=cached;
        if(layer!=null && layer.color==ui.accent && layer.image.getWidth()==w && layer.image.getHeight()==h){
            palette=layer.color;
            sky=layer.image;
        }
        if(sky==null||sky.getWidth()!=w||sky.getHeight()!=h||palette!=ui.accent){
            palette=ui.accent;
            sky=new BufferedImage(w,h,BufferedImage.TYPE_INT_ARGB_PRE);
            var painter=sky.createGraphics();
            try {render(painter,w,h);} finally {painter.dispose();}
            cached=new Layer(palette,sky);
        }
        // Blit at 1:1 regardless of the fractional desktop layout scale.
        g.setTransform(new AffineTransform());
        g.drawImage(sky,(int)Math.round(tx.getTranslateX()+x*tx.getScaleX()),
            (int)Math.round(tx.getTranslateY()+y*tx.getScaleY()),null);
        g.setTransform(tx);
    }

    private void render(Graphics2D g,int w,int h){
        int base=0x151b20;
        int light=blend(0xffe298,palette,.47);
        int sun=(int)(w*.773),line=(int)(h*.55);
        g.setPaint(new GradientPaint(0,0,new Color(blend(0x102435,palette,.11)),0,line,new Color(light)));
        g.fillRect(0,0,w,h);
        g.setPaint(new RadialGradientPaint(sun,line*.7f,h*.65f,new float[]{0,.34f,1},
            new Color[]{new Color(0xffffce),new Color(light|0xa0000000,true),new Color(light,true)}));
        g.fillRect(0,0,w,h);
        int block=Math.max(1,h/92);
        Random seed=new Random(761);
        g.setColor(new Color(0xffffdb));
        g.fillRect(sun-h/13,line-h/4,h/6,h/6);
        for(int i=0;i<28;i++){
            int x=sun+seed.nextInt(h*3)-2*h,y=seed.nextInt(line*2/3);
            g.setColor(new Color(255,255,217,seed.nextInt(50)+18));
            int span=block*(10+seed.nextInt(38));
            g.fillRect(x,y,span,block*2);
            g.fillRect(x+span/3,y-block*2,span/2,block*2);
        }
        // Terraced ridges, then two near banks framing a lake.
        for(int layer=0;layer<4;layer++){
            int color=switch(layer){
                case 0->blend(0x446d69,light,.48);
                case 1->blend(0x234b52,palette,.27);
                case 2->blend(0x12353f,palette,.13);
                default->0x10272c;
            };
            int stride=block*(2+layer);
            int previous=h;
            for(int x=0;x<w;x+=stride){
                double u=(x-sun)/(double)h;
                double valley=Math.min(1,Math.abs(u+.08*Math.sin(layer*5)));
                double ridge=.51+layer*.112-valley*(.30+layer*.04)
                    +.067*Math.sin(8*u+layer*3)+.028*Math.sin(19*u+layer*5)+.024*seed.nextDouble();
                int y=(int)(ridge*h/stride)*stride;
                if(layer<2&&y>line+h/12)y=line+h/12;
                // Taper the banks into the water instead of cutting off both faces vertically.
                if(layer>=2){
                    double bank=layer==2?.30:.58;
                    y+=Math.max(0,(int)((bank-Math.abs(u))*h*2.5/stride)*stride);
                    if(y>=h){previous=h;continue;}
                }
                g.setColor(new Color(color));
                g.fillRect(x,y,stride,h-y);
                if((x>sun&&previous>y)||(x<sun&&previous<y)){
                    g.setColor(new Color(blend(color,light,.13)));
                    g.fillRect(x,y,stride/2,Math.abs(y-previous)+stride);
                }
                previous=y;
                if(layer==1||layer>1&&y<h*.8&&seed.nextBoolean()){
                    int unit=layer==1?block:layer==2?block*2:block*3;
                    pine(g,x,y+unit,unit,seed.nextInt(4)+3,color);
                }
            }
            if(layer==1){
                g.setPaint(new GradientPaint(0,line,new Color(blend(0x529287,light,.38)),0,h,new Color(0x113242)));
                g.fillRect(0,line+h/13,w,h);
                for(int i=0;i<190;i++){
                    int x=sun+(int)(seed.nextGaussian()*.24*h),y=line+h/13+seed.nextInt(h/3);
                    g.setColor(new Color(255,249,171,Math.abs(x-sun)<h/10?115:35));
                    g.fillRect(x,y,block*(2+seed.nextInt(13)),block);
                }
            }
        }
        pine(g,w-h/7,h*3/4,block*4,7,0x0a181e);
        pine(g,w-h/3,h*3/4,block*3,5,0x0a181e);
        g.setPaint(new LinearGradientPaint(0,0,w,0,new float[]{0,.29f,.54f,.74f,1},
            new Color[]{new Color(base),new Color(0x171f24),new Color(0xdf141e23,true),
                new Color(0x00172323,true),new Color(0x22111f26,true)}));
        g.fillRect(0,0,w,h);
        g.setPaint(new GradientPaint(0,h*.65f,new Color(0x00121a20,true),0,h,new Color(0xd00e141a,true)));
        g.fillRect(0,0,w,h);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        var mask=new RoundRectangle2D.Double(.5,.5,w-1,h-1,h*.14,h*.14);
        var outside=new Area(new Rectangle(0,0,w,h));outside.subtract(new Area(mask));
        g.setComposite(AlphaComposite.Clear);g.fill(outside);
        g.setComposite(AlphaComposite.SrcOver);
        g.setColor(new Color(255,255,255,36));g.draw(mask);
    }

    private static void pine(Graphics2D g,int x,int y,int size,int tiers,int color){
        g.setColor(new Color(color));
        for(int i=0;i<tiers;i++){
            int span=(i/2+1)*size;
            g.fillRect(x-span,y-(tiers-i)*size*2,span*2,size*2);
            g.fillRect(x-span-size,y-(tiers-i)*size*2+size,span*2+2*size,size);
        }
    }
}
