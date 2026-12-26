package dev.vclip.gui;

import dev.vclip.ReplayEngine;
import dev.vclip.config.Settings;
import dev.vclip.storage.*;
import java.awt.*;
import java.awt.geom.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.List;

public final class Studio extends Preferences {
    private static final String[] PAGES={"Overview","Media library","Recording","Audio","Performance","Storage","Settings"};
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
    private void editMovie(Storage.Entry entry){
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
    private void projects(){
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
    public void drag(int x,int y){if(movie!=null)movie.ruler.drag(x,y);if(photo!=null&&photo.dragging())photo.drag(x,y);}
    public void release(int x,int y){if(movie!=null)movie.ruler.release();if(photo!=null)photo.release(x,y);}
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
    public boolean redraw(){return changed() || (movie!=null&&movie.redraw()) || System.nanoTime()<animateUntil;}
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
        int side=W<1080?178:206;
        x=side+28;w=W-x-28;
        round(0,0,W,H,0,BG);
        round(0,0,side,H,0,NAV);
        round(side-1,0,1,H,0,LINE);
        g.setColor(new Color(0x8868ff));
        g.fillPolygon(new int[]{24,34,43,38,35},new int[]{28,28,48,57,57},5);
        g.setColor(new Color(0xb6a4ff));
        g.fillPolygon(new int[]{36,49,59,45},new int[]{57,28,28,57},4);
        text("VClip",68,41,25,INK,true,100);
        round(135,31,34,21,6,0x2c2548);
        center("2.0",135,41,34,12,LILAC,true);
        int yy=102;
        for(int i=0;i<PAGES.length;i++){
            if(i==0 || i==2){
                if(i==2) yy+=23;
                text(i==0?"WORKSPACE":"PREFERENCES",27,yy-13,11,MUTED,true,140);
                yy+=9;
            }
            int index=i;
            boolean hot=hit(14,yy,side-28,42,"",()->{
                page=index;scroll=0;
                if(index==3)engine.library.inputs();
                if(index<2)engine.library.refresh(engine.settings());
            });
            if(i==page || hot) round(14,yy,side-28,42,9,i==page?0x322950:tint(NAV,FIELD));
            if(i==page)round(14,yy+9,3,24,2,LILAC);
            int color=i==page?0xd7ccff:hot?INK:SUB;
            icon(PAGES[i],27,yy+11,20,color);
            text(PAGES[i],59,yy+21,15,color,i==page,side-76);
            yy+=47;
        }
        round(22,H-76,side-44,1,0,LINE);
        if(hit(14,H-61,side-28,44,"Minecraft Controls",controls))round(14,H-61,side-28,44,9,FIELD);
        icon("keys",27,H-49,20,SUB);text("Keybinds",59,H-39,14,SUB,true,112);
        text(PAGES[page],x,42,26,INK,true,w-240);
        int bx=W-241;
        round(x,73,w,1,0,LINE);
        boolean busy=engine.saving();
        boolean hot=hit(bx,23,163,39,busy?"Cancel the current save":"Save buffered gameplay",busy?engine::cancel:engine::save);
        round(bx,23,163,39,10,hot?tint(PURPLE,0x906bff):PURPLE);
        icon(busy?"close":"save",bx+14,33,19,INK);
        text(busy?"Cancel save":"Save clip",bx+42,42,15,INK,true,114);
        if(!busy){round(bx+117,31,36,23,6,0x6042c9);center(binding,bx+119,42,32,12,INK,true);}
        iconButton("close","Close",W-58,26,this::escape);
        var lib=engine.library.index;
        if(page==0)overview(lib);
        else if(page==1)library(lib);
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
            round(left,top,nw,39,10,0x33384e);
            round(left+8,top+11,3,17,2,LILAC);
            hit(left,top,nw,39,n.text(),()->details("VClip",n.text()));
            center(n.text(),left+10,top+19,nw-20,14,INK,true);
        }
        if(modal!=null)dialog();
        tooltip(W,H);
        g=null;
    }
    private void overview(Library.Index index){
        var cfg=engine.settings();
        var live=engine.live();
        double secs=live==null?0:live.video().ring.displaySeconds();
        int hero=H<660?142:166;
        int y=83;
        panel(x,y,w,hero);
        var old=g.getClip();
        g.clip(new RoundRectangle2D.Double(x+1,y+1,w-2,hero-2,28,28));
        g.setPaint(new GradientPaint(x,y,new Color(0x242137),x+w,y+hero,new Color(0x171c2d)));
        g.fillRect(x,y,w,hero);
        g.setClip(old);
        int inset=22;
        boolean ready=secs>0;
        int col=ready?MINT:LILAC;
        dot(x+inset+4,y+26,9,col);
        text("REPLAY  /  "+(ready?"READY":engine.status().toUpperCase(Locale.ROOT)),x+inset+18,y+26,12,col,true,w-250);
        String info=live==null?engine.diagnostics():"Capture resumes when you return to play";
        if(info.isBlank())info=cfg.recordingEnabled?"Join a world to start capturing":"Enable the buffer in Recording";
        text(info,x+inset,y+50,14,SUB,false,w-235);
        String counter=String.format(Locale.ROOT,"%02d:%02d",(int)secs/60,(int)secs%60);
        int right=x+w-inset;
        String duration=" / "+cfg.clipDurationSeconds+" s";
        int dx=right-length(duration,15,false);
        text(counter,dx-length(counter,30,true)-3,y+34,30,INK,true,139);
        text(duration,dx,y+39,15,SUB,false,120);
        int track=w-2*inset,ty=y+hero-78;
        round(x+inset,ty,track,6,3,0x3a3c55);
        int filled=(int)(track*Math.clamp(secs/cfg.clipDurationSeconds,0,1));
        if(filled>0)round(x+inset,ty,filled,6,3,MINT);
        for(int i=1;i<12;i++)round(x+inset+i*track/12,ty,2,6,0,CARD);
        int gap=track/4;
        Settings actual=live==null?cfg:live.video().cfg;
        String[] values={label(actual.quality),actual.width()+" × "+actual.height(),actual.fps+" FPS",live==null?"Offline":codec(live.video().codec)};
        String[] titles={"Profile","Frame size","Target rate","Encoder"};
        for(int i=0;i<4;i++){
            int ix=x+inset+gap*i;
            if(i>0)round(ix-13,y+hero-53,1,35,0,0x37394e);
            text(titles[i],ix,y+hero-47,13,SUB,false,gap-16);
            text(values[i],ix,y+hero-25,16,INK,true,gap-16);
        }
        y+=hero+14;
        int cell=(w-28)/3;
        stat(x,y,cell,"Performance","Buffer memory",bytes(memory())+" / "+cfg.memoryMiB+" MiB");
        stat(x+cell+14,y,cell,"Storage","Free space",bytes(index.free()));
        stat(x+2*(cell+14),y,w-2*(cell+14),"My Clips","Saved clips",""+index.entries().size());
        y+=102;
        text("Recent clips",x,y,19,INK,true,w-150);
        button("Library  ›",x+w-98,y-16,98,32,false,()->{page=1;offset=0;});
        y+=32;
        grid(index.entries(),0,3,1,y,Math.min(290,H-y-(edited?74:19)));
    }
    private void stat(int x,int y,int w,String id,String title,String value){
        panel(x,y,w,72);
        if(hit(x,y,w,72,"Open "+id,()->{page=id.equals("Performance")?4:id.equals("Storage")?5:1;scroll=0;}))
            round(x+1,y+1,w-2,70,14,tint(CARD,FIELD));
        round(x+14,y+17,38,38,11,0x302b49);
        icon(id,x+23,y+26,20,LILAC);
        text(title,x+65,y+23,13,SUB,false,w-73);
        text(value,x+65,y+47,16,INK,true,w-73);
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
        if(cached!=media||!key.equals(filter)){
            if(cached!=media)selection.clear();
            cached=media;filter=key;
            engine.library.search(engine.settings(),search,order,kind);
        }
        results=engine.library.filtered;
        button(kind,x,130,120,33,false,()->choose("Show",List.of("All media","Videos","Images","Exports"),kind,s->{kind=s;offset=0;selection.clear();}));
        button(listView?"Grid view":"List view",x+128,130,108,33,false,()->listView=!listView);
        button(selecting?"Done":"Select",x+244,130,87,33,selecting,()->{selection.clear();selecting=!selecting;});
        int cols=listView?1:w>1140?4:3,bottom=H-(edited?102:36);
        int rows=Math.max(1,(bottom-185)/(listView?68:204)),per=cols*rows;
        pageSize=per;
        offset=Math.min(offset/per,Math.max(0,results.size()-1)/per)*per;
        if(!selecting)button("Projects",x+340,130,110,33,false,this::projects);
        if(selecting){
            button("Select page",x+340,130,112,33,false,results.isEmpty()?null:()->selection.addAll(results.subList(offset,Math.min(offset+per,results.size()))));
            button("Delete ("+selection.size()+")",x+460,130,112,33,false,selection.isEmpty()?null:()->remove(List.copyOf(selection)));
        }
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
    private void optionsFor(Storage.Entry entry){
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
            round(x,y,w,62,9,selection.contains(e)?0x372d5a:hot?FIELD:CARD);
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
            actions(e,x+w,y+15);
        }
    }
    private void grid(List<Storage.Entry> files,int first,int cols,int rows,int y,int h){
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
            panel(left,top,cw,h);
            boolean hot=hit(left,top,cw,h,length(entry.name(),14,true)>cw-24?entry.name():"",()->pick(entry));
            Shape old=g.getClip();
            g.clip(new RoundRectangle2D.Double(left+1,top+1,cw-2,h-2,28,28));
            round(left,top,cw,ph,0,0x232532);
            if(detail!=null && detail.image()!=null){
                var img=detail.image();
                double scale=Math.min(cw/(double)img.getWidth(),ph/(double)img.getHeight());
                int iw=(int)Math.ceil(img.getWidth()*scale),ih=(int)Math.ceil(img.getHeight()*scale);
                g.clipRect(left,top,cw,ph);
                g.drawImage(img,left+(cw-iw)/2,top+(ph-ih)/2,iw,ih,null);
            }else center(detail==null?"Preview pending":"Preview unavailable",left,top+ph/2,cw,13,SUB,false);
            if(hot){
                g.setColor(new Color(0,0,0,80));g.fillRect(left,top,cw,ph);
                dot(left+cw/2,top+ph/2,38,PURPLE);icon("play",left+cw/2-10,top+ph/2-10,20,INK);
            }
            g.setClip(old);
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
    }
}
