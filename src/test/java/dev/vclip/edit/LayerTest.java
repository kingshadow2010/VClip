package dev.vclip.edit;

import dev.vclip.encoder.*;
import dev.vclip.storage.*;
import dev.vclip.media.Pictures;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;
import static dev.vclip.edit.Cut.*;
import static dev.vclip.edit.Cut.Param.*;

@EnabledIfEnvironmentVariable(named="VCLIP_EDIT_FFMPEG",matches=".+")
class LayerTest {
    @TempDir Path dir;
    final List<Storage.Entry> media=new ArrayList<>();
    Tools tools;
    Part base,upper;
    private Part image(String label,Color color,int lane,boolean keyed)throws Exception{
        var image=new BufferedImage(320,180,BufferedImage.TYPE_INT_ARGB);
        var g=image.createGraphics();
        try{
            g.setColor(color);g.fillRect(0,0,320,180);
            if(keyed){
                g.setColor(Color.GREEN);g.fillRect(0,0,90,180);
                g.setComposite(java.awt.AlphaComposite.Clear);g.fillRect(255,0,65,180);
            }
        }finally{g.dispose();}
        var entry=Catalog.inspect(Pictures.save(image,dir,label,0));
        media.add(entry);
        var source=Source.from(entry,new MediaInfo("image",320,180,0,false,0));
        return new Part(source,lane,0,0,SECOND,Map.of());
    }
    @BeforeEach void setup()throws Exception{
        var exe=Path.of(System.getenv("VCLIP_EDIT_FFMPEG"));
        tools=new Tools(exe.toString(),exe.resolveSibling(exe.getFileName().toString().replace("ffmpeg","ffprobe")).toString());
        base=image("Blue",Color.BLUE,0,false);
        upper=image("Red",Color.RED,1,false);
    }
    private static void await(BooleanSupplier ok)throws Exception{
        for(int n=0;n<1000&&!ok.getAsBoolean();n++)Thread.sleep(20);
        assertTrue(ok.getAsBoolean(),"Worker timeout");
    }
    private static void check(Color expected,Color actual){
        assertTrue(Math.abs(expected.getRed()-actual.getRed())<25&&Math.abs(expected.getBlue()-actual.getBlue())<25&&
                Math.abs(expected.getGreen()-actual.getGreen())<25,expected+" vs "+actual);
    }
    private void verify(Part overlay,int frame,Color... colors)throws Exception{
        var timeline=Cut.start(base.source(),30).replace(0,base).replace(-1,overlay);
        var store=new Projects(dir);
        String name="Layer"+UUID.randomUUID().toString().substring(0,8);
        store.write(name,timeline,false);
        assertEquals(timeline,store.read(name));
        try(var job=new MovieExport();var player=new Monitor()){
            var error=new AtomicReference<String>();
            player.request(tools,media,timeline,frame*SECOND/30,320,false,error::set);
            await(()->!player.loading);
            assertNull(error.get());assertNotNull(player.frame);
            var output=new AtomicReference<Path>();
            job.start(tools,media,timeline,new MovieExport.Profile(320,180,30,4,128,false),dir,name,output::set);
            await(()->!job.running);
            assertNotNull(output.get(),job.status);
            var file=dir.resolve(name+".rgb");
            Processes.run(List.of(tools.ffmpeg(),"-v","error","-xerror","-i",output.get().toString(),
                    "-pix_fmt","rgb24","-f","rawvideo",file.toString()),15);
            byte[] raw=Files.readAllBytes(file);
            assertEquals(320*180*3*30,raw.length);
            for(int n=0;n<colors.length;n++){
                int x=40+120*n,index=((frame*180+90)*320+x)*3;
                check(colors[n],new Color(player.frame.image().getRGB(x,90)));
                check(colors[n],new Color(raw[index]&255,raw[index+1]&255,raw[index+2]&255));
            }
        }
    }
    @Test void matteAndAnimatedOpacity()throws Exception{
        verify(upper.adjust(MASK,2).adjust(MASK_W,45).adjust(FEATHER,10).adjust(EXPAND,4)
                .key(MASK_X,0,-25,Curve.Linear).key(MASK_X,SECOND*4/5,25,Curve.Linear)
                .key(OPACITY,0,0,Curve.Linear).key(OPACITY,SECOND*4/5,100,Curve.Linear),
                12,Color.BLUE,new Color(127,0,127),Color.BLUE);
        verify(upper.adjust(MASK,4).adjust(INVERT,1).adjust(ANGLE,10),15,Color.RED,Color.BLUE,Color.RED);
    }
    @Test void animatedGeometry()throws Exception{
        // At the midpoint, a 90 degree turn leaves just the center covered.
        var p=upper.key(ROTATION,0,0,Curve.Linear).key(ROTATION,SECOND,180,Curve.Linear);
        verify(p,15,Color.BLUE,Color.RED,Color.BLUE);
        var zoom=upper.key(SCALE,0,25,Curve.Bezier).key(SCALE,SECOND,100,Curve.Linear);
        verify(zoom,10,Color.BLUE,Color.RED,Color.BLUE);
        verify(zoom,26,Color.RED,Color.RED,Color.RED);
        verify(p.key(SCALE,0,50,Curve.EaseIn).key(SCALE,SECOND,100,Curve.Linear),15,
                Color.BLUE,Color.RED,Color.BLUE);
    }
    @Test void animatedColorAndShake()throws Exception{
        var p=upper.key(SATURATION,0,100,Curve.Linear).key(SATURATION,SECOND/2,0,Curve.Linear)
                .key(BRIGHTNESS,0,0,Curve.Linear).key(BRIGHTNESS,SECOND/2,25,Curve.Linear);
        verify(p,15,new Color(150,150,150));
        assertEquals(upper,Grade.reset(p));
        var shake=upper.key(SHAKE,0,0,Curve.Linear).key(SHAKE,SECOND/2,15,Curve.EaseOut);
        verify(shake,15,Color.RED,Color.RED,Color.BLUE);
    }
    @Test void transparentKey()throws Exception{
        var p=image("Key",Color.RED,1,true).adjust(KEY_RANGE,15);
        verify(p,12,Color.BLUE,Color.RED,Color.BLUE);
    }
    @Test void layerBlend()throws Exception{
        verify(upper.adjust(BLEND,1).adjust(MASK,1),12,Color.BLUE,Color.MAGENTA,Color.BLUE);
        verify(upper.adjust(BLEND,2).adjust(MASK,3),12,Color.BLUE,Color.BLACK,Color.BLUE);
    }
    @Test void lateLayerUsesItsOwnClock()throws Exception{
        // The entry is halfway through at frame 12. A seek and continuous
        // decode must agree even with multiple alpha and frame-sync filters.
        var p=upper.range(0,SECOND*4/5).place(1,SECOND/5)
                .adjust(KEY_RANGE,5).adjust(BLEND,1).adjust(ENTRANCE,5).adjust(FADE_IN,400);
        verify(p,3,Color.BLUE);
        verify(p,12,new Color(127,0,255));
        verify(p,24,Color.MAGENTA);
    }
    @Test void wipesAndSlides()throws Exception{
        verify(upper.adjust(ENTRANCE,2).adjust(FADE_IN,800),12,Color.RED,Color.BLUE,Color.BLUE);
        verify(upper.adjust(EXIT,3).adjust(FADE_OUT,800),21,Color.BLUE,Color.BLUE,Color.RED);
    }
    @Test void presetRoundTrip()throws Exception{
        var store=new Projects(dir);
        var style=upper.adjust(ENTRANCE,4).adjust(EXIT,3).adjust(FADE_IN,200).adjust(FADE_OUT,450);
        store.saveTransition("Pop",style);
        assertEquals(List.of("Pop"),store.transitions().recent());
        assertThrows(FileAlreadyExistsException.class,()->store.saveTransition("Pop",style));
        assertThrows(IllegalArgumentException.class,()->store.saveTransition("../bad",style));
        assertEquals(style,store.loadTransition("Pop").apply(upper));
        assertEquals(280,store.loadTransition("Pop").apply(upper.adjust(KEY_RGB,280)).value(KEY_RGB));
    }
    @Test void fadeZoomAndBlur()throws Exception{
        verify(upper.adjust(ENTRANCE,1).adjust(FADE_IN,800),12,new Color(127,0,0));
        verify(upper.adjust(ENTRANCE,4).adjust(FADE_IN,800),12,new Color(127,0,127));
        verify(upper.adjust(EXIT,5).adjust(FADE_OUT,800),18,new Color(127,0,127));
    }
}
