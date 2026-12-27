package dev.vclip.gui;

import java.awt.*;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.util.LinkedHashMap;

/** Rasterize visible stills once per device size. The single animated storyboard bypasses this cache. */
final class PreviewTiles {
    private static final int MAX_PIXELS=3*1024*1024;
    private record Key(BufferedImage source,int width,int height){}
    private final LinkedHashMap<Key,BufferedImage> tiles=new LinkedHashMap<>(16,.75f,true);
    private int pixels;

    void draw(Graphics2D g,BufferedImage source,int x,int y,int w,int h){
        var tx=g.getTransform();
        int left=(int)Math.floor(tx.getTranslateX()+x*tx.getScaleX());
        int top=(int)Math.floor(tx.getTranslateY()+y*tx.getScaleY());
        int width=(int)Math.ceil(tx.getTranslateX()+(x+w)*tx.getScaleX())-left;
        int height=(int)Math.ceil(tx.getTranslateY()+(y+h)*tx.getScaleY())-top;
        if(width<1||height<1)return;
        Key key=new Key(source,width,height);
        var tile=tiles.get(key);
        if(tile==null){
            while(!tiles.isEmpty()&&(tiles.size()>=12||pixels+width*height>MAX_PIXELS)){
                var old=tiles.pollFirstEntry().getValue();
                pixels-=old.getWidth()*old.getHeight();
            }
            tile=new BufferedImage(width,height,BufferedImage.TYPE_INT_RGB);
            var painter=tile.createGraphics();
            try{
                painter.setColor(new Color(Canvas.CARD));
                painter.fillRect(0,0,width,height);
                painter.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                double factor=Math.max(width/(double)source.getWidth(),height/(double)source.getHeight());
                int iw=(int)Math.ceil(source.getWidth()*factor),ih=(int)Math.ceil(source.getHeight()*factor);
                painter.drawImage(source,(width-iw)/2,(height-ih)/2,iw,ih,null);
            }finally{painter.dispose();}
            if(width*height<=MAX_PIXELS){
                pixels+=width*height;
                tiles.put(key,tile);
            }
        }
        g.setTransform(new AffineTransform());
        g.drawImage(tile,left,top,null);
        g.setTransform(tx);
    }
}
