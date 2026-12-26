package dev.vclip.gui;

import dev.vclip.storage.*;
import dev.vclip.storage.Storage.Entry;
import java.awt.*;
import java.awt.geom.RoundRectangle2D;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import static dev.vclip.gui.StudioShell.*;

/** Home is a local feed. Only ask for thumbnail decodes inside the visible viewport. */
final class Home {
    private final Studio ui;
    private static final DateTimeFormatter DATE=DateTimeFormatter.ofPattern("MMM d · HH:mm",Locale.ENGLISH);
    private static final String[] FILTERS={"All media","Clips","Screenshots","Exports"};
    private int filter;
    Home(Studio ui){this.ui=ui;}

    void draw(Library.Index index,String binding){
        int x=ui.x, right=ui.W-22, side=Math.clamp(ui.W*23/100,234,320);
        int width=right-side-16-x;
        int bottom=ui.H-(ui.edited||ui.engine.applying()?67:0);
        int columns=Math.clamp((width+14)/202,3,6);
        int gap=14, cw=(width+gap)/columns-gap, ph=Math.clamp(cw*9/16,100,152);
        var lib=ui.engine.library;
        var shelves=lib.shelves;
        List<Entry> feed=switch(filter){
            case 1->index.entries();
            case 2->shelves.images();
            case 3->shelves.exports();
            default->lib.media;
        };
        int first=114, row=ph+108;
        int bar=first+row*2-47, gallery=bar+47;
        int fullWidth=(width+gap)/(columns-1)-gap;
        int stride=fullWidth*9/16+64;
        int rows=Math.min(4,Math.max(1,(feed.size()+columns-2)/(columns-1)));
        ui.maxScroll=Math.max(0,gallery+rows*stride+52-bottom);
        ui.scroll=Math.min(ui.scroll,ui.maxScroll);
        int y=first-ui.scroll;
        ui.clip(x-4,55,width+8,bottom);
        heading("Catch Up",x,y-29,width,"Videos");
        if(y+ph+48>55){
            projectCard(x,y,cw,ph+44);
            var clips=index.entries();
            int count=Math.min(clips.size(),columns-1);
            int start=x+cw+gap;
            if(count==0) empty(start,y,width-cw-gap,ph+44,false,binding);
            for(int i=0;i<count;i++){
                int size=(width-cw)/count-gap;
                tile(clips.get(i),start+i*(size+gap),y,size,ph,true);
            }
        }
        y+=row;
        heading("Screenshots",x,y-29,width,"Images");
        if(y+ph+48>55){
            var photos=shelves.images();
            int count=Math.min(photos.size(),columns);
            if(count==0)empty(x,y,width,ph+44,true,binding);
            for(int i=0;i<count;i++){
                int size=(width+gap)/count-gap;
                tile(photos.get(i),x+i*(size+gap),y,size,ph,true);
            }
        }
        int cy=bar-ui.scroll;
        int left=x;
        for(int i=0;i<FILTERS.length;i++){
            int id=i;
            int size=ui.length(FILTERS[i],13,true)+26;
            boolean hot=ui.hit(left,cy,size,31,"",()->{filter=id;ui.scroll=bar-73;});
            ui.round(left,cy,size,31,16,i==filter?0x85a833:EDGE);
            ui.round(left+1,cy+1,size-2,29,15,hot?EDGE:CHROME);
            ui.center(FILTERS[i],left,cy+15,size,13,i==filter?INK:0xc1c1c3,true);
            left+=size+8;
        }
        int top=gallery-ui.scroll;
        if(feed.isEmpty())ui.center("Nothing here yet",x,top+45,width,15,GRAY,false);
        for(int r=0;r<rows;r++){
            if(top+stride>55&&top<bottom)for(int i=0;i<columns-1;i++){
                int at=r*(columns-1)+i;
                if(at>=feed.size())break;
                tile(feed.get(at),x+i*(fullWidth+gap),top,fullWidth,stride-64,false);
            }
            top+=stride;
        }
        if(ui.hit(x,top,width,32,"",()->ui.collection(switch(filter){
            case 1->"Videos";case 2->"Images";default->FILTERS[filter];
        })))ui.round(x,top,width,32,7,CHROME);
        ui.center("Open media library  ›",x,top+16,width,14,INK,true);
        ui.clip(0,0,ui.W,ui.H);
        sidebar(right-side,71,side,bottom-71,index);
    }

    private void heading(String title,int x,int cy,int w,String kind){
        if(cy<33)return;
        ui.text(title,x,cy,22,INK,false,w-110);
        boolean hot=ui.hit(x+w-78,cy-14,78,28,"",()->ui.collection(kind));
        ui.text("View all",x+w-70,cy,13,hot?INK:GRAY,true,53);
        ui.icon("next",x+w-16,cy-7,15,hot?INK:GRAY);
    }

    private void panel(int x,int y,int w,int h){
        ui.round(x,y,w,h,7,EDGE);
        ui.round(x+1,y+1,w-2,h-2,6,CHROME);
    }

    private void projectCard(int x,int y,int w,int h){
        panel(x,y,w,h);
        boolean hot=ui.hit(x,y,w,h,"Saved edits and recovery copies",ui::projects);
        int mid=y+h/2;
        ui.dot(x+w/2,mid-36,36,hot?0x808aff:0x5865f2);
        ui.icon("folder",x+w/2-10,mid-46,20,INK);
        ui.center("My projects",x,mid,w,14,INK,true);
        var lib=ui.engine.library;
        int count=lib.recent.size()+lib.recentPhotos.size();
        ui.center(count==0?"Video and photo edits":count+" recent",x,mid+19,w,12,GRAY,false);
        ui.round(x+w/2-36,mid+36,72,27,6,hot?0x66666a:0x414141);
        ui.round(x+w/2-35,mid+37,70,25,5,hot?EDGE:0x202020);
        ui.center("Open",x,mid+49,w,13,INK,true);
    }

    private void empty(int x,int y,int w,int h,boolean image,String binding){
        panel(x,y,w,h);
        int mid=y+h/2;
        boolean hot=ui.hit(x,y,w,h,image?"Open keybindings":"Recording settings",image?ui.controls:()->ui.navigate(2));
        ui.dot(x+w/2,mid-28,38,hot?0x464649:0x2b2b2e);
        ui.icon(image?"photo":"film",x+w/2-10,mid-38,20,INK);
        ui.center(image?"No screenshots yet":"No clips yet",x,mid+10,w,16,INK,true);
        String hint=image?"Set your screenshot key in Controls":ui.engine.settings().recordingEnabled?
                "Press "+binding+" during gameplay to save a clip":"Enable instant replay in Recording";
        ui.center(hint,x+8,mid+34,w-16,13,GRAY,false);
    }

    private void tile(Entry entry,int x,int y,int w,int h,boolean stack){
        boolean image=Catalog.still(entry.path());
        var detail=ui.engine.library.detail(entry);
        var info=detail==null?null:detail.info();
        // Avoid turning a single 16:9 recording into a panoramic crop on a sparse shelf.
        int full=w;
        boolean wide=stack&&w>h*3;
        if(wide){
            h+=44;
            w=Math.min(h*16/9,full-194);
        }
        boolean hot=ui.hit(x,y,w,wide?h:h+44,entry.name(),()->ui.openFile.accept(entry.path()));
        if(stack){
            ui.round(x+12,y,w-24,24,8,0x333335);
            ui.round(x+6,y+4,w-12,24,8,0x535355);
            y+=8;h-=8;
        }
        var g=ui.g;
        var old=g.getClip();
        g.clip(new RoundRectangle2D.Double(x,y,w,h,14,14));
        ui.round(x,y,w,h,0,0x222225);
        if(detail!=null&&detail.image()!=null){
            var img=detail.image();
            double factor=Math.max(w/(double)img.getWidth(),h/(double)img.getHeight());
            int iw=(int)Math.ceil(img.getWidth()*factor),ih=(int)Math.ceil(img.getHeight()*factor);
            g.drawImage(img,x+(w-iw)/2,y+(h-ih)/2,iw,ih,null);
        }else ui.center(detail==null?"Loading…":"Preview unavailable",x,y+h/2,w,13,GRAY,false);
        if(hot){
            g.setColor(new Color(0,0,0,80));g.fillRect(x,y,w,h);
            ui.dot(x+w/2,y+h/2,36,BLACK);
            ui.icon(image?"photo":"play",x+w/2-9,y+h/2-9,18,INK);
        }
        if(info!=null&&info.duration()>0){
            int secs=(int)Math.round(info.duration());
            String duration=String.format(Locale.ROOT,"%d:%02d",secs/60,secs%60);
            int size=ui.length(duration,12,true)+14;
            g.setColor(new Color(0,0,0,175));g.fillRoundRect(x+w-size-7,y+h-28,size,21,15,15);
            ui.center(duration,x+w-size-7,y+h-18,size,12,INK,true);
        }
        g.setClip(old);
        String name=entry.name();
        int end=name.lastIndexOf('.');
        String title=end>0?name.substring(0,end):name;
        String date=DATE.format(Instant.ofEpochMilli(entry.created()).atZone(ZoneId.systemDefault()));
        if(wide){
            int left=x+w+18, width=full-w-22, mid=y+h/2;
            ui.text(title,left,mid-47,15,INK,true,width);
            ui.text(date,left,mid-21,13,GRAY,false,width);
            String dimensions=info==null?"":info.width()+" × "+info.height()+"   ·   ";
            ui.text(dimensions+bytes(entry.bytes()),left,mid+1,13,GRAY,false,width);
            if(image||ui.engine.library.tools()!=null){
                boolean edit=ui.hit(left,mid+25,85,32,image?"Edit image":"Edit video",()->{
                    if(image)ui.editPhoto(entry);else ui.editMovie(entry);
                });
                ui.round(left,mid+25,85,32,7,edit?0x393939:0x222222);
                ui.icon("edit",left+14,mid+33,16,INK);
                ui.text("Edit",left+39,mid+41,14,INK,true,42);
                left+=90;
            }
            ui.iconButton("folder","Open location",left,mid+25,()->ui.openFile.accept(entry.path().getParent()));
            ui.iconButton("more","Media actions",left+37,mid+25,()->ui.optionsFor(entry));
            return;
        }
        int mid=y+h+23;
        ui.dot(x+14,mid,28,image?0x322748:0x253728);
        ui.icon(image?"photo":"film",x+6,mid-8,16,image?0xc8aaff:0xb1ed77);
        ui.text(title,x+36,mid-9,13,INK,true,w-64);
        ui.text(date,x+36,mid+9,12,GRAY,false,w-60);
        ui.iconButton("more","Media actions",x+w-30,mid-16,()->ui.optionsFor(entry));
    }

    private void sidebar(int x,int y,int w,int space,Library.Index index){
        var engine=ui.engine;
        var live=engine.live();
        var cfg=engine.settings();
        var profile=live==null?cfg:live.video().cfg;
        int line=Math.clamp((space-207)/8,30,41);
        int h=130+4*line;
        panel(x,y,w,h);
        ui.text(cfg.desktopCapture?"Desktop replay":"Instant Replay",x+15,y+25,16,INK,true,w-62);
        ui.iconButton("gear","Recording settings",x+w-42,y+9,()->ui.navigate(2));
        String status=engine.status();
        int color=status.equals("Active")?MINT:cfg.recordingEnabled?0xffc86a:GRAY;
        String hint=engine.diagnostics();
        ui.hit(x+10,y+43,w-20,33,hint.isBlank()?status:hint,()->ui.navigate(2));
        ui.dot(x+20,y+59,8,color);
        ui.text(status,x+33,y+59,14,color,true,w-126);
        double seconds=live==null?0:live.video().ring.displaySeconds();
        String time=(int)seconds+" / "+profile.clipDurationSeconds+"s";
        ui.text(time,x+w-16-ui.length(time,13,true),y+59,13,INK,true,84);
        ui.round(x+16,y+83,w-32,5,3,0x343434);
        int fill=(int)((w-32)*Math.clamp(seconds/profile.clipDurationSeconds,0,1));
        if(fill>0)ui.round(x+16,y+83,fill,5,3,LIME);
        int at=y+98;
        row(x,at,w,line,"Recording","Quality",label(profile.quality),2);
        row(x,at+line,w,line,"film","Encoder",live==null?"Offline":codec(live.video().codec),2);
        row(x,at+line*2,w,line,"Audio","Audio",engine.audioError().isBlank()?label(profile.audioMode):"Check device",3);
        row(x,at+line*3,w,line,"Performance","Memory",bytes(ui.memory())+" / "+profile.memoryMiB+" MiB",4);
        y+=h+14;
        int storage=60+line*3;
        panel(x,y,w,storage);
        ui.text("Storage",x+15,y+25,16,INK,true,w-64);
        ui.iconButton("folder","Open clips folder",x+w-42,y+9,()->ui.openFile.accept(index.folder()));
        row(x,y+45,w,line,"film","Saved clips",""+index.entries().size(),1);
        row(x,y+45+line,w,line,"folder","Clips on disk",bytes(index.used()),5);
        row(x,y+45+line*2,w,line,"Storage","Available",bytes(index.free()),5);
    }

    private void row(int x,int y,int w,int h,String icon,String label,String value,int page){
        int width=ui.length(label,13,false);
        boolean hot=ui.hit(x+7,y,w-14,h,label+" · "+value,()->ui.navigate(page));
        if(hot)ui.round(x+7,y,w-14,h,6,0x282828);
        ui.icon(icon,x+15,y+h/2-9,18,GRAY);
        ui.text(label,x+43,y+h/2,13,0xbfbfc2,false,width);
        int max=w-width-65;
        ui.text(value,x+w-15-Math.min(max,ui.length(value,13,true)),y+h/2,13,INK,true,max);
    }
}
