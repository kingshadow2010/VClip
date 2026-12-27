package dev.vclip.gui;

import dev.vclip.ReplayEngine;
import dev.vclip.storage.*;
import java.awt.*;
import java.awt.geom.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.List;

public final class Studio extends StudioShell {
    Runnable snapshot=()->engine.notice("Use the screenshot key in game");
    private final List<Card> cards=new ArrayList<>();
    private record Card(Rectangle box,Storage.Entry entry){}
    private Storage.Entry hoverFile;
    private long hoverStart;
    private Workspace lastWorkspace;
    public void context(int px,int py){
        if(modal!=null||photo!=null)return;
        if(movie!=null){movie.context(px,py);dirty=true;return;}
        for(var card:cards)if(card.box.contains(px,py)){optionsFor(card.entry);dirty=true;return;}
    }
    @Override void editor(boolean image){
        var files=image?engine.library.shelves.images():engine.library.media.stream()
            .filter(e->!Catalog.still(e.path())).limit(1).toList();
        if(files.isEmpty()){collection(image?"Images":"Videos");engine.notice(image?"Take a screenshot to start editing":"Save a clip to start editing");return;}
        var entry=files.getFirst();
        if(image)editPhoto(entry);else editMovie(entry);
    }
    String platform="Fabric";
    final Skyline sky=new Skyline();
    private final Home home=new Home(this);
    private static final DateTimeFormatter DATE=DateTimeFormatter.ofPattern("MMM d, yyyy   HH:mm",Locale.ENGLISH);
    private final Runnable close;
    private String search="", order="Newest first";
    private int offset;
    private List<Storage.Entry> cached, results;
    private String filter,kind="All media";
    private boolean listView,selecting;
    private final Set<Storage.Entry> selection=new LinkedHashSet<>();
    private int pageSize;
    PhotoWorkspace photo;
    VideoWorkspace movie;
    private record Loaded(String name,dev.vclip.edit.Cut cut){}
    private volatile Loaded loaded;
    private record Still(String name,Storage.Entry file,dev.vclip.media.PhotoProject project){}
    private volatile Still loadedPhoto;
    void editMovie(Storage.Entry entry){
        var detail=engine.library.detail(entry);
        if(detail==null||detail.info()==null){
            message("Footage unavailable",detail==null?"Loading metadata · try again shortly":detail.error());
            return;
        }
        if(engine.library.tools()==null){message("FFmpeg unavailable","Check Settings and refresh.");return;}
        try{
            var source=dev.vclip.edit.Cut.Source.from(entry,detail.info());
            int rate=engine.settings().fps;
            movie=new VideoWorkspace(this,dev.vclip.edit.Cut.start(source,rate),null);
        }catch(IllegalArgumentException bad){message("Cannot edit clip",bad.getMessage());}
    }
    @Override void projects(){
        var recent=new ArrayList<>(engine.library.recent);
        String prefix="Photo  ·  ";
        for(String photoName:engine.library.recentPhotos)recent.add(prefix+photoName);
        if(recent.isEmpty()){message("No saved projects","Choose Edit on a clip or screenshot to get started.");return;}
        choose("Open project",recent,"",label->{
            if(label.startsWith(prefix)){
                String name=label.substring(prefix.length());
                engine.library.loadPhoto(name,(file,recipe)->loadedPhoto=new Still(name,file,recipe));
            }else engine.library.loadProject(label,c->loaded=new Loaded(label,c));
        });
    }
    public boolean movieKey(String action){
        if(photo!=null&&modal==null&&"Save".equals(action)){photo.project(false);dirty=true;return true;}
        if(movie==null||modal!=null)return false;
        movie.shortcut(action);dirty=true;return true;
    }
    void editPhoto(Storage.Entry entry){photo=new PhotoWorkspace(this,entry);}
    public void drag(int x,int y){if(movie!=null)movie.drag(x,y);if(photo!=null&&photo.dragging())photo.drag(x,y);}
    public void release(int x,int y){if(movie!=null)movie.release();if(photo!=null)photo.release(x,y);}
    public void history(boolean undo){
        if(movie!=null&&modal==null){movie.s.undo(undo);dirty=true;}
        if(photo!=null&&modal==null){
            if(undo)photo.session.undo();else photo.session.redo();
            dirty=true;
        }
    }
    public void dispose(){
        if(photo!=null){photo.session.close();engine.library.refresh(engine.settings());}
        photo=null;
        if(movie!=null){
            movie.s.close();movie=null;
            engine.library.refresh(engine.settings());
        }
    }
    @Override public void wheel(double d){
        if(movie!=null&&modal==null){movie.ruler.scroll(d);return;}
        if(photo!=null&&modal==null)return;
        if(modal==null&&page==1&&results!=null){
            if(d>0)offset=Math.max(0,offset-pageSize);
            else if(offset+pageSize<results.size())offset+=pageSize;
            clearFocus();dirty=true;
        }else super.wheel(d);
    }

    public Studio(ReplayEngine engine, Runnable close, Runnable controls){
        this.engine=engine;this.close=close;this.controls=controls;
        openFile=engine.library::open;
        draft=engine.settings().copy();
        engine.library.refresh(engine.settings());
    }
    public boolean changed(){return dirty || imported!=null;}
    public boolean redraw(){return changed() || tooltipDue() || (movie!=null&&movie.redraw()) || System.nanoTime()<animateUntil;}
    public void escape(){
        clearFocus();
        if(modal!=null) modal=null;
        else if(movie!=null){if(movie.exit())dispose();}
        else if(photo!=null){
            if(photo.session.saving)message("Exporting","Wait for the copy to finish saving");
            else if(photo.session.changed())confirm("Leave without saving?","Save the project first to keep a named copy.","Leave",this::dispose);
            else dispose();
        }
        else if(edited) confirm("Discard unsaved changes?","Your saved configuration will stay in place.","Discard",close);
        else close.run();
        dirty=true;
    }
    public void draw(Graphics2D draw,int width,int height,int mouseX,int mouseY,String binding) {
        begin(draw,mouseX,mouseY);
        cards.clear();
        accent=Workspace.COLORS.get(engine.library.workspace.accent());
        if(imported!=null){draft=imported;imported=null;edited=true;engine.notice("Import staged · review before applying");}
        W=width;H=height;
        if(loadedPhoto!=null&&modal==null&&movie==null&&photo==null){
            var restored=loadedPhoto;loadedPhoto=null;
            photo=new PhotoWorkspace(this,restored.file(),restored.name(),restored.project().edits());
        }
        if(loaded!=null&&modal==null&&movie==null&&photo==null){
            var project=loaded;loaded=null;
            if(engine.library.tools()==null)message("FFmpeg unavailable","Check Settings and refresh the library.");
            else movie=new VideoWorkspace(this,project.cut(),project.name());
        }
        if(movie!=null||photo!=null){
            if(movie!=null)movie.draw();else photo.draw();
            if(modal!=null)dialog();
            tooltip(W,H);g=null;
            return;
        }
        var lib=engine.library.index;
        desktop(lib,binding);
        if(page==0)home.draw(lib,binding);
        else if(page==1)library(lib);
        else if(page==7)About.draw(this);
        else preferences();
        if(edited || engine.applying()) {
            round(x-1,H-67,w+2,67,0,BG);
            round(x,H-67,w,1,0,LINE);
            text(engine.applying()?"Applying…":"Unsaved changes",x,H-34,14,LILAC,true,w-260);
            button("Revert",W-269,H-52,102,36,false,()->{draft=engine.settings().copy();edited=false;});
            button("Apply changes",W-157,H-52,129,36,true,this::apply);
        }
        var n=engine.notice();
        if(n.until()>System.nanoTime() && modal==null) {
            int nw=Math.min(w,length(n.text(),14,true)+40), left=x+(w-nw)/2,top=H-(edited?115:57);
            double fade=Math.clamp((n.until()-System.nanoTime())/200000000.,0,1);
            if(fade<1){top+=(int)(14*(1-fade));animateUntil=n.until();}
            round(left,top,nw,39,10,LINE);
            round(left+1,top+1,nw-2,37,9,FIELD);
            round(left+8,top+11,3,17,2,LILAC);
            hit(left,top,nw,39,n.text(),()->details("VClip",n.text()));
            center(n.text(),left+10,top+19,nw-20,14,INK,true);
        }
        if(modal!=null)dialog();
        tooltip(W,H);
        g=null;
    }
    @Override boolean screenshots(){return kind.equals("Images");}
    void collection(String name){
        kind=name;search="";offset=0;selection.clear();selecting=false;
        navigate(1);
    }

    @Override void searchMedia(){
        edit("Search media","Enter part of a filename or clear to show all",search,s->{
            collection("All media");
            search=s;
        });
    }

    private void library(Library.Index lib){
        int sw=w-384;
        button(search.isBlank()?"Search by filename…":"Find   "+search,x,83,sw,37,false,
            ()->edit("Search clips","Enter part of a filename or clear to show all",search,s->{search=s;offset=0;}));
        button(order,x+sw+12,83,143,37,false,()->choose("Sort clips",List.of("Newest first","Oldest first","Largest first","Smallest first"),order,s->{order=s;offset=0;}));
        button("Refresh",x+sw+167,83,88,37,false,()->engine.library.refresh(engine.settings()));
        button("Open folder",x+sw+267,83,117,37,false,()->openFile.accept(lib.folder()));
        var media=engine.library.media;
        String key=search+"\n"+order+"\n"+kind;
        if(cached!=media||!key.equals(filter)||lastWorkspace!=engine.library.workspace){
            lastWorkspace=engine.library.workspace;
            if(cached!=media)selection.clear();
            cached=media;filter=key;
            engine.library.search(engine.settings(),search,order,kind);
        }
        results=engine.library.filtered;
        button(kind,x,130,120,33,false,()->choose("Show",List.of("All media","Videos","Images","Exports","Favorites"),kind,s->{kind=s;offset=0;selection.clear();}));
        button(listView?"Grid view":"List view",x+128,130,108,33,false,()->listView=!listView);
        button(selecting?"Done":"Select",x+244,130,87,33,selecting,()->{selection.clear();selecting=!selecting;});
        int cols=listView?1:w>1220?4:3,bottom=H-(edited?102:36);
        int rows=Math.max(1,(bottom-185)/(listView?68:204)),per=cols*rows;
        pageSize=per;
        offset=Math.min(offset/per,Math.max(0,results.size()-1)/per)*per;
        if(!selecting)button("Projects",x+340,130,110,33,false,this::projects);
        if(selecting){
            button("Select page",x+340,130,112,33,false,results.isEmpty()?null:()->selection.addAll(results.subList(offset,Math.min(offset+per,results.size()))));
            button("Delete ("+selection.size()+")",x+460,130,112,33,false,selection.isEmpty()?null:()->remove(List.copyOf(selection)));
        }
        if(selecting)button("Favorite",x+580,130,100,33,false,selection.isEmpty()?null:()->engine.library.favorite(List.copyOf(selection),true));
        if(listView&&!results.isEmpty())list(results,offset,rows);
        else grid(results,offset,cols,rows,176,Math.min(310,(bottom-185)/rows-12));
        text(results.size()+" results    ·    "+bytes(lib.used())+" of clips",x,bottom,14,SUB,false,w-220);
        if(offset>0)iconButton("back","Previous page",W-192,bottom-16,()->offset-=per);
        center((offset/per+1)+"   /   "+Math.max(1,(results.size()+per-1)/per),W-154,bottom,82,14,INK,true);
        if(offset+per<results.size())iconButton("next","Next page",W-60,bottom-16,()->offset+=per);
    }
    private void remove(List<Storage.Entry> items){
        String hint=items.size()==1?items.getFirst().name():"This permanently removes "+items.size()+" original files.";
        confirm("Permanently delete media?",hint,"Delete",()->{engine.library.delete(engine.settings(),items);selection.clear();});
    }
    private void pick(Storage.Entry entry){
        if(page==1&&selecting){if(!selection.add(entry))selection.remove(entry);}
        else openFile.accept(entry.path());
    }
    private void actions(Storage.Entry entry,int right,int top){
        iconButton("more","Media actions",right-102,top,()->optionsFor(entry));
        iconButton("folder","Open location",right-70,top,()->openFile.accept(entry.path().getParent()));
        iconButton("trash","Delete file",right-38,top,()->remove(List.of(entry)));
    }
    void optionsFor(Storage.Entry entry){
        var choices=new ArrayList<>(List.of("Open","Details","Rename"));
        if(Catalog.still(entry.path()))choices.addFirst("Edit image");
        else if(engine.library.tools()!=null)choices.addFirst("Edit video");
        choose(entry.name(),choices,"",choice->{
            if(choice.equals("Edit video"))editMovie(entry);
            if(choice.equals("Edit image"))editPhoto(entry);
            if(choice.equals("Open"))openFile.accept(entry.path());
            if(choice.equals("Rename"))edit("Rename","Keep the existing extension",entry.name().substring(0,entry.name().lastIndexOf('.')),
                    name->engine.library.rename(engine.settings(),entry,name));
            if(choice.equals("Details")){
                var d=engine.library.detail(entry);
                var m=d==null?null:d.info();
                String desc=m==null?(d==null?"Loading metadata":d.error()):describe(m)+" · "+m.codec()+(m.audio()?" · audio":"");
                details(entry.name(),desc+" · "+entry.bytes()+" bytes · "+entry.path());
            }
        });
    }
    private String describe(MediaInfo info){
        if(info==null)return "—";
        String dimensions=info.width()+"×"+info.height();
        return info.duration()>0?dimensions+String.format(Locale.ROOT," · %.1fs",info.duration())+
                (info.fps()>0?String.format(Locale.ROOT," · %.2f fps",info.fps()):""):dimensions;
    }
    private void list(List<Storage.Entry> files,int first,int count){
        LocalDate previous=null;
        for(int i=0;i<count&&first+i<files.size();i++){
            var e=files.get(first+i);
            var d=engine.library.detail(e);
            int y=176+i*68;
            var date=Instant.ofEpochMilli(e.created()).atZone(ZoneId.systemDefault());
            boolean hot=hit(x,y,w,62,e.name(),()->pick(e));
            round(x,y,w,62,9,selection.contains(e)?blend(CARD,accent,.16):hot?FIELD:CARD);
            if(d!=null&&d.image()!=null){
                var im=d.image();
                double factor=Math.min(84./im.getWidth(),48./im.getHeight());
                int iw=(int)(im.getWidth()*factor),ih=(int)(im.getHeight()*factor);
                g.drawImage(im,x+52-iw/2,y+31-ih/2,iw,ih,null);
            }
            text(e.name(),x+105,y+19,15,INK,true,w-372);
            text(describe(d==null?null:d.info())+"  ·  "+bytes(e.bytes()),x+105,y+42,13,SUB,false,w-372);
            if(!date.toLocalDate().equals(previous))text(date.toLocalDate().toString(),x+w-245,y+20,13,LILAC,true,124);
            previous=date.toLocalDate();
            text(date.toLocalTime().toString().substring(0,5),x+w-245,y+41,13,MUTED,false,124);
            cards.add(new Card(new Rectangle(x,y,w,62),e));
            star(e,x+w-285,y+15);
            actions(e,x+w,y+15);
        }
    }
    void grid(List<Storage.Entry> files,int first,int cols,int rows,int y,int h){
        grid(files,first,cols,rows,y,h,w);
    }
    private void star(Storage.Entry entry,int x,int y){
        boolean starred=engine.library.workspace.starred(entry);
        boolean hot=hit(x,y,32,32,starred?"Remove favorite":"Add favorite",()->engine.library.favorite(List.of(entry),!starred));
        round(x+2,y+2,28,28,8,hot?FIELD:BG);
        icon("favorite",x+7,y+7,18,starred||hot?accent:SUB);
    }
    void grid(List<Storage.Entry> files,int first,int cols,int rows,int y,int h,int w){
        boolean hovering=false;
        if(files.isEmpty()){
            panel(x,y,w,h);
            icon("My Clips",x+w/2-15,y+h/2-43,30,LILAC);
            center(page==1?"No matching media":"No clips yet",x,y+h/2+7,w,17,INK,true);
            center(page==1?"Change the filter or capture a clip or screenshot":"Saved replays will appear here",x,y+h/2+31,w,14,SUB,false);
        }
        int cw=(w+14)/cols-14;
        for(int i=0;i<cols*rows && first+i<files.size();i++) {
            var entry=files.get(first+i);
            var detail=engine.library.detail(entry);
            var info=detail==null?null:detail.info();
            int left=x+(i%cols)*(cw+14),top=y+(i/cols)*(h+12),ph=h-79;
            if(top+h<54||top>H)continue;
            panel(left,top,cw,h);
            cards.add(new Card(new Rectangle(left,Math.max(54,top),cw,Math.min(top+h,H-(edited?67:0))-Math.max(54,top)),entry));
            boolean hot=hit(left,top,cw,h,length(entry.name(),14,true)>cw-24?entry.name():"",()->pick(entry));
            boolean still=Catalog.still(entry.path());
            hot=hot&&modal==null;
            if(hot){
                hovering=true;
                if(!entry.equals(hoverFile)){hoverFile=entry;hoverStart=System.nanoTime();}
                round(left,top-2,cw,h+2,15,tint(LINE,accent));
                round(left+1,top-1,cw-2,h,14,FIELD);
            }
            Shape old=g.getClip();
            g.clip(new RoundRectangle2D.Double(left+1,top+1,cw-2,h-2,28,28));
            round(left,top,cw,ph,0,0x202428);
            if(detail!=null && detail.image()!=null){
                var img=detail.image();
                double scale=Math.max(cw/(double)img.getWidth(),ph/(double)img.getHeight());
                int iw=(int)Math.ceil(img.getWidth()*scale),ih=(int)Math.ceil(img.getHeight()*scale);
                g.clipRect(left,top,cw,ph);
                g.drawImage(img,left+(cw-iw)/2,top+(ph-ih)/2,iw,ih,null);
                if(hot&&!still&&info!=null&&System.nanoTime()-hoverStart>500000000L){
                    var strip=engine.library.storyboard(entry);
                    if(strip!=null){
                        int frame=(int)((System.nanoTime()-hoverStart)/250000000L)%Math.clamp((int)(info.duration()*4),1,12);
                        int sx=frame%4*384,sy=frame/4*216;
                        double factor=Math.max(cw/384.,ph/216.);
                        int dx=(int)(192*factor),dy=(int)(108*factor);
                        g.drawImage(strip,left+cw/2-dx,top+ph/2-dy,left+cw/2+dx,top+ph/2+dy,sx,sy,sx+384,sy+216,null);
                        round(left,top+ph-3,cw*(frame+1)/12,3,1,accent);
                    }
                }
            }else if(detail==null){
                int shift=(int)((System.nanoTime()/6000000L)%(cw+90))-90;
                round(left+shift,top,90,ph,12,FIELD);
            }else center("Preview unavailable",left,top+ph/2,cw,13,SUB,false);
            g.setClip(old);
            boolean exported=engine.library.exports(engine.settings()).equals(entry.path().getParent());
            String type=exported?(still?"Image export":"Video export"):still?"Screenshot":"Replay";
            int badge=length(type,12,true)+20;
            round(left+10,top+10,badge,23,6,BG);
            center(type,left+10,top+21,badge,12,exported?accent:INK,true);
            star(entry,left+cw-41,top+5);
            if(hot&&!selecting){
                round(left+8,top+ph-38,34,33,8,BG);
                iconButton("edit",still?"Edit screenshot":"Edit video",left+9,top+ph-38,()->{if(still)editPhoto(entry);else editMovie(entry);});
            }
            if(page==1&&selection.contains(entry)) {
                round(left+8,top+8,74,23,6,PURPLE);
                center("Selected",left+8,top+19,74,12,INK,true);
            }
            if(info!=null&&info.duration()>0) {
                round(left+cw-65,top+ph-29,55,21,6,0x101116);
                center(String.format(Locale.ROOT,"%.1fs",info.duration()),left+cw-65,top+ph-19,55,12,INK,true);
            }
            text(entry.name(),left+12,top+ph+17,14,INK,true,cw-24);
            text((info==null?"—":info.width()+"×"+info.height())+"   ·   "+bytes(entry.bytes()),left+12,top+ph+39,12,SUB,false,cw-108);
            text(DATE.format(Instant.ofEpochMilli(entry.created()).atZone(ZoneId.systemDefault())),left+12,top+ph+60,12,MUTED,false,cw-108);
            actions(entry,left+cw,top+ph+32);
        }
        if(!hovering)hoverFile=null;
    }
}
