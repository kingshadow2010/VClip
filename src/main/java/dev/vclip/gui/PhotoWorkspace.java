package dev.vclip.gui;

import dev.vclip.media.*;
import dev.vclip.storage.*;
import java.awt.*;
import java.util.*;
import java.util.List;
import static dev.vclip.media.Photo.Tool;

final class PhotoWorkspace {
    private final Studio ui;
    final PhotoSession session;
    private final Rectangle area=new Rectangle();
    private final ArrayList<Photo.Point> stroke=new ArrayList<>();
    private boolean original;
    private Tool tool=Tool.CROP;
    private int color=0x68f1cf,size=7,fontSize=48;
    private String font="SansSerif",caption="",overlay="";

    PhotoWorkspace(Studio studio,Storage.Entry source){
        this(studio,source,null,List.of());
    }
    PhotoWorkspace(Studio studio,Storage.Entry source,String name,List<Photo.Edit> edits){
        ui=studio;
        session=new PhotoSession(source,studio.engine.library,name,edits);
    }
    void project(boolean copy){
        if(session.saving||session.loading)return;
        Runnable refresh=()->ui.engine.library.refresh(ui.engine.settings());
        String name=session.name;
        if(copy||name==null||name.startsWith("Recovery ")){
            ui.edit("Save photo project","Name the editable copy","",v->session.saveProject(v,false,refresh));
        }else session.saveProject(name,true,refresh);
    }
    private String title(Tool op){
        String name=op.name().toLowerCase(Locale.ROOT).replace('_',' ');
        return Character.toUpperCase(name.charAt(0))+name.substring(1);
    }
    private void tools(String name,Tool... tools){
        ui.choose(name,Arrays.stream(tools).map(this::title).toList(),"",v->{
            Tool op=Arrays.stream(tools).filter(t->title(t).equals(v)).findFirst().orElseThrow();
            switch(op){
                case ROTATE,FLIP_HORIZONTAL,FLIP_VERTICAL,GRAYSCALE -> session.add(Photo.Edit.effect(op,0));
                case RESIZE -> ui.edit("Resize proportionally","Width in pixels · aspect ratio stays fixed","1280",s->{
                    int width=Integer.parseInt(s);
                    var im=session.preview;
                    if(im==null||width<1||width>8192||width*(double)im.height()/im.width()>8192
                            ||width*(double)width*im.height()/im.width()>16777216)
                        throw new IllegalArgumentException("Choose a smaller image size");
                    session.add(Photo.Edit.effect(op,width));
                });
                case BLUR,SHARPEN,VIGNETTE,EXPOSURE,BRIGHTNESS,CONTRAST,SATURATION,WARMTH,TINT -> {
                    boolean positive=op==Tool.BLUR||op==Tool.SHARPEN||op==Tool.VIGNETTE;
                    ui.edit(title(op),positive?"Strength from 1 to 100":"Adjustment from -100 to 100","25",s->{
                        int n=Integer.parseInt(s);
                        if(n<(positive?1:-100)||n>100)throw new IllegalArgumentException("Outside adjustment range");
                        session.add(Photo.Edit.effect(op,n/100.));
                    });
                }
                case TEXT -> ui.edit("Text","Click the image to place the caption",caption,s->{
                    if(s.isBlank()||s.length()>160)throw new IllegalArgumentException("Use 1–160 characters");
                    caption=s;tool=op;
                });
                case OVERLAY -> {
                    var files=ui.engine.library.media.stream().filter(e->Catalog.still(e.path())).toList();
                    if(files.isEmpty()){ui.message("No images","Add an image to the screenshot folder");return;}
                    var labels=java.util.stream.IntStream.range(0,files.size()).mapToObj(i->(i+1)+"   "+files.get(i).name()).toList();
                    ui.choose("Overlay an image",labels,"",choice->{overlay=files.get(labels.indexOf(choice)).path().toString();tool=op;});
                }
                default -> tool=op;
            }
        });
    }
    private void number(String title,int value,java.util.function.IntConsumer setter){
        ui.edit(title,"1–240 at a 1280 pixel long edge",String.valueOf(value),v->{
            int n=Integer.parseInt(v);
            if(n<1||n>240)throw new IllegalArgumentException("Choose 1–240");
            setter.accept(n);
        });
    }
    private void save(){
        var formats=new ArrayList<>(List.of("PNG · lossless","JPEG · "+ui.engine.settings().jpegQuality+"%"));
        if(session.hasArtwork())formats.add("Transparent PNG · graphics only");
        ui.choose("Export a copy",formats,"",v->{
            var cfg=ui.engine.settings();
            session.export(ui.engine.library.exports(cfg),v.startsWith("JPEG")?cfg.jpegQuality:0,v.startsWith("Transparent"),path->{
                ui.engine.notice("Exported · "+path.getFileName());
                ui.engine.library.refresh(ui.engine.settings());
            });
        });
    }
    void draw(){
        int w=ui.W,h=ui.H;
        ui.round(0,0,w,h,0,Canvas.BG);
        ui.iconButton("back","Return to library",20,18,ui::escape);
        ui.text("Photo studio",65,34,19,Canvas.INK,true,152);
        ui.text((session.name==null?session.original.name():session.name)+(session.changed()?"  •":""),210,34,14,Canvas.SUB,false,w-839);
        boolean ready=!session.loading&&!session.saving&&session.preview!=null;
        ui.button("Save",w-603,16,72,36,false,ready?()->project(false):null);
        ui.button("Save as",w-523,16,85,36,false,ready?()->project(true):null);
        ui.button("Undo",w-430,16,72,36,false,session.undoable()?session::undo:null);
        ui.button("Redo",w-350,16,72,36,false,session.redoable()?session::redo:null);
        ui.button(original?"Edited":"Original",w-270,16,96,36,original,()->original=!original);
        boolean available=ready;
        ui.button(session.saving?"Saving…":"Export copy",w-166,16,146,36,true,available?this::save:null);
        ui.round(0,67,w,1,0,Canvas.LINE);
        int x=w-248;
        ui.round(x,68,248,h-68,0,Canvas.NAV);
        x+=18;
        ui.text("EDIT IMAGE",x,98,12,Canvas.LILAC,true,200);
        ui.button("Transform",x,119,212,36,false,()->tools("Transform",Tool.CROP,Tool.RESIZE,Tool.ROTATE,Tool.FLIP_HORIZONTAL,Tool.FLIP_VERTICAL));
        ui.button("Light & color",x,162,212,36,false,()->tools("Light & color",Tool.BRIGHTNESS,Tool.EXPOSURE,Tool.CONTRAST,Tool.SATURATION,Tool.WARMTH,Tool.TINT,Tool.GRAYSCALE));
        ui.button("Detail & depth",x,205,212,36,false,()->tools("Detail & depth",Tool.BLUR,Tool.SHARPEN,Tool.VIGNETTE,Tool.BLUR_AREA));
        ui.button("Annotate",x,248,212,36,false,()->tools("Annotate",Tool.DRAW,Tool.HIGHLIGHT,Tool.ERASE,Tool.BOX,Tool.ELLIPSE,Tool.ARROW,Tool.TEXT,Tool.OVERLAY));
        ui.text("BRUSH & TEXT",x,317,12,Canvas.LILAC,true,204);
        ui.button(String.format(Locale.ROOT,"#%06X",color),x,337,212,36,false,()->ui.edit("Color","Six hex digits",String.format(Locale.ROOT,"%06X",color),v->{
            if(!v.matches("[a-fA-F0-9]{6}"))throw new IllegalArgumentException("Expected RRGGBB");
            color=Integer.parseInt(v,16);
        }));
        ui.dot(x+24,355,16,color);
        ui.button("Brush   "+size,x,380,103,36,false,()->number("Brush size",size,n->size=n));
        ui.button("Text   "+fontSize,x+109,380,103,36,false,()->number("Text size",fontSize,n->fontSize=n));
        ui.button(font,x,423,212,36,false,()->ui.edit("Installed font","Enter an installed family name",font,v->{
            if(!new Font(v,Font.PLAIN,12).getFamily().equalsIgnoreCase(v))throw new IllegalArgumentException("Font unavailable");
            font=v;
        }));
        ui.text("ACTIVE TOOL",x,493,12,Canvas.MUTED,true,212);
        ui.text(title(tool),x,520,18,Canvas.INK,true,212);
        ui.text(tool==Tool.TEXT?"Click to place text":"Drag on the edited image",x,548,14,Canvas.SUB,false,212);
        var frame=original?session.before:session.preview;
        if(frame!=null){
            var im=frame.pixels();
            double factor=Math.min((w-300.)/im.getWidth(),(h-161.)/im.getHeight());
            int iw=Math.max(1,(int)(im.getWidth()*factor)),ih=Math.max(1,(int)(im.getHeight()*factor));
            area.setBounds((w-248-iw)/2,78+(h-141-ih)/2,iw,ih);
            ui.g.drawImage(im,area.x,area.y,iw,ih,null);
            if(!original&&available)ui.hit(area.x,area.y,iw,ih,"",()->{stroke.clear();drag(ui.clickX,ui.clickY);});
            if(!stroke.isEmpty())guide();
            ui.text((original?"Original":"Edited")+"   ·   "+frame.width()+" × "+frame.height(),24,h-30,14,Canvas.SUB,false,245);
        }
        String status=session.error.isEmpty()?(session.loading?"Rendering preview…":session.changed()?"Unsaved edits":session.output):session.error;
        ui.text(status,278,h-30,14,session.error.isEmpty()?Canvas.LILAC:Canvas.RED,true,w-549);
    }
    private int px(Photo.Point p){return area.x+(int)(area.width*p.x());}
    private int py(Photo.Point p){return area.y+(int)(area.height*p.y());}
    private void guide(){
        var g=ui.g;
        var a=stroke.getFirst();var b=stroke.getLast();
        int x=Math.min(px(a),px(b)),y=Math.min(py(a),py(b)),w=Math.abs(px(a)-px(b)),h=Math.abs(py(a)-py(b));
        g.setColor(new Color(tool==Tool.CROP?Canvas.MINT:color));
        g.setStroke(new BasicStroke(2));
        switch(tool){
            case DRAW,HIGHLIGHT,ERASE -> {
                for(int i=1;i<stroke.size();i++){
                    var prev=stroke.get(i-1);var next=stroke.get(i);
                    g.drawLine(px(prev),py(prev),px(next),py(next));
                }
            }
            case ARROW -> g.drawLine(px(a),py(a),px(b),py(b));
            case ELLIPSE -> g.drawOval(x,y,w,h);
            default -> g.drawRect(x,y,w,h);
        }
    }
    void drag(int x,int y){
        if(stroke.size()<4096)stroke.add(new Photo.Point(Math.clamp((x-area.x)/(double)area.width,0,1),
                Math.clamp((y-area.y)/(double)area.height,0,1)));
        ui.dirty=true;
    }
    boolean dragging(){return !stroke.isEmpty();}
    void release(int x,int y){
        if(!dragging())return;
        drag(x,y);
        var first=stroke.getFirst();var last=stroke.getLast();
        if(tool==Tool.TEXT||tool==Tool.DRAW||tool==Tool.HIGHLIGHT||tool==Tool.ERASE||tool==Tool.ARROW||
                (Math.abs(px(first)-px(last))>=2&&Math.abs(py(first)-py(last))>=2)){
            session.add(new Photo.Edit(tool,tool==Tool.TEXT?fontSize:size,color,tool==Tool.TEXT?caption:overlay,font,stroke));
        }
        stroke.clear();
    }
}
