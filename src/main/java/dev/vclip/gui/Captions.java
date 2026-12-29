package dev.vclip.gui;

import dev.vclip.edit.*;
import java.nio.file.*;
import java.util.*;
import java.util.function.*;
import static dev.vclip.edit.Cut.*;

final class Captions {
    private final Studio ui;
    private final VideoSession s;
    Captions(Studio ui,VideoSession s){this.ui=ui;this.s=s;}

    void open(){
        Part p=s.part();
        Title t=p==null?null:p.source().title();
        var options=new ArrayList<>(List.of("New caption","Import SRT","Export track to SRT","Open subtitle folder"));
        if(t!=null)options.addAll(List.of("Edit words","Typeface","Size","Text color","Weight","Outline",
                "Shadow","Style presets","Typewriter","Entrance","Background opacity","Alignment","Vertical position","Length","Fade in and out","Merge with next caption"));
        Path folder=ui.engine.library.projects().folder().resolve("subtitles");
        ui.choose("Titles & captions",options,"",v->{
            switch(v){
                case "New caption"->ui.edit(v,"Separate lines with | \u00b7 drag either end to trim","",words->
                    track(lane->change(()->{
                        var source=Title.caption(words.replace('|','\n')).source();
                        return s.cut().replace(-1,new Part(source,lane,s.time,0,3*SECOND,Map.of()));
                    },s.cut().parts().size())));
                case "Open subtitle folder"->s.inspect(()->Files.createDirectories(folder),ui.openFile::accept);
                case "Import SRT"->s.inspect(()->{
                    Files.createDirectories(folder);
                    try(var files=Files.list(folder)){
                        return files.filter(f->f.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".srt"))
                                .map(f->f.getFileName().toString()).sorted().toList();
                    }
                },files->{
                    if(files.isEmpty()){ui.message("No subtitles","Use Open subtitle folder to add a UTF-8 .srt file.");return;}
                    ui.choose("Import at original cue times",files,"",file->track(lane->{
                        Cut original=s.cut();
                        s.inspect(()->Subtitles.read(folder.resolve(file),original,lane),next->{
                            if(s.cut()==original)change(()->next,original.parts().size());
                            else ui.message("Import cancelled","Timeline changed. Retry the import.");
                        });
                    }));
                });
                case "Export track to SRT"->track(lane->{
                    Cut snapshot=s.cut();
                    s.inspect(()->Subtitles.write(folder,snapshot,lane),file->ui.message("Subtitles saved",file.getFileName().toString()));
                });
                case "Style presets"->presets(p,t);
                case "Typewriter"->ui.edit(v,"Reveal time in ms, 0 to disable, max 60000",""+t.revealMs(),
                        n->replace(p,()->t.typewriter(Integer.parseInt(n)).replace(p)));
                case "Entrance"->ui.choose(v,LayerEffects.EDGES,LayerEffects.EDGES.get(p.value(Param.ENTRANCE)),effect->
                        ui.edit(effect,"Entrance in milliseconds, 0 to 5000","400",n->replace(p,()->
                                p.adjust(Param.ENTRANCE,LayerEffects.EDGES.indexOf(effect)).adjust(Param.FADE_IN,Integer.parseInt(n)))));
                case "Merge with next caption"->merge(p);
                case "Length"->ui.edit(v,"Duration in milliseconds",""+p.length()/120,n->
                    replace(p,()->new Part(p.source(),p.lane(),p.start(),p.offset(),Integer.parseInt(n)*120L,
                            p.settings(),p.keys(),p.group(),p.look())));
                case "Fade in and out"->ui.edit(v,"Milliseconds per side \u00b7 0 to 5000","250",n->replace(p,()->
                        p.adjust(Param.FADE_IN,Integer.parseInt(n)).adjust(Param.FADE_OUT,Integer.parseInt(n))));
                default->style(v,p,t);
            }
        });
    }
    private void presets(Part p,Title t){
        var styles=new LinkedHashMap<String,Title>();
        styles.put("Subtitle",Title.caption(t.text()));
        styles.put("Headline",new Title(t.text(),"SansSerif",112,true,0xffffff,0,true,0,1,50));
        styles.put("Lower third",new Title(t.text(),"SansSerif",58,true,0xcbff65,0,false,82,0,80));
        styles.put("Typewriter",new Title(t.text(),"Monospaced",64,false,0xffffff,1,true,45,1,50,1000));
        var seen=new HashSet<Title>();
        for(var layer:s.cut().parts()){
            Title other=layer.source().title();
            if(other==null||layer==p||!seen.add(other.words(t.text())))continue;
            styles.put("From "+Cut.laneName(layer.lane())+" #"+seen.size()+" · "+other.text().lines().findFirst().orElse(""),other.words(t.text()));
        }
        ui.choose("Reuse title style",List.copyOf(styles.keySet()),"",v->replace(p,()->styles.get(v).replace(p)));
    }
    private void track(IntConsumer action){
        ui.choose("Choose a video track",s.cut().lanes(false),"",lane->action.accept(s.cut().lanes(true).indexOf(lane)));
    }
    private void change(Supplier<Cut> action,int index){
        try{s.apply(action.get());s.selected=index;}
        catch(IllegalArgumentException error){ui.message("Caption unchanged",error.getMessage());}
    }
    private void replace(Part p,Supplier<Part> action){
        int index=s.cut().parts().indexOf(p);
        if(index>=0)change(()->s.cut().replace(index,action.get()),index);
    }
    private void merge(Part p){
        var next=s.cut().parts().stream().filter(q->q.lane()==p.lane()&&q.start()==p.end()&&q.source().title()!=null)
                .findFirst().orElse(null);
        if(next==null){ui.message("No adjacent caption","Move the next caption flush against this one.");return;}
        ui.confirm("Merge captions?","Use the first caption's style, position and timing effects.","Merge",()->{
            var cut=s.cut();int a=cut.parts().indexOf(p),b=cut.parts().indexOf(next);
            change(()->{
                var t=p.source().title();
                String text=t.text().equals(next.source().title().text())?t.text():t.text()+" "+next.source().title().text();
                var combined=new Part(t.words(text).source(),p.lane(),p.start(),0,p.length()+next.length(),
                        p.settings(),p.keys(),p.group(),p.look());
                return cut.replace(b).replace(a-(a>b?1:0),combined);
            },a-(a>b?1:0));
        });
    }
    private void style(String key,Part p,Title t){
        var values=List.of(t.text().replace('\n','|'),t.family(),""+t.size(),String.format("%06X",t.rgb()),
                t.bold()?"Bold":"Regular",""+t.outline(),t.shadow()?"On":"Off",""+t.panel(),
                List.of("Left","Center","Right").get(t.align()),""+t.baseline());
        var names=List.of("Edit words","Typeface","Size","Text color","Weight","Outline","Shadow",
                "Background opacity","Alignment","Vertical position");
        int index=names.indexOf(key);
        Consumer<String> apply=value->replace(p,()->{
            var v=new ArrayList<>(values);v.set(index,value);
            return new Title(index==0?value.replace('|','\n'):t.text(),v.get(1),Integer.parseInt(v.get(2)),
                    v.get(4).equals("Bold"),Integer.parseInt(v.get(3),16),Integer.parseInt(v.get(5)),
                    v.get(6).equals("On"),Integer.parseInt(v.get(7)),List.of("Left","Center","Right").indexOf(v.get(8)),
                    Integer.parseInt(v.get(9)),t.revealMs()).replace(p);
        });
        switch(index){
            case 1->s.inspect(()->Arrays.asList(java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment()
                    .getAvailableFontFamilyNames()),fonts->ui.choose(key,fonts,t.family(),apply));
            case 4->ui.choose(key,List.of("Regular","Bold"),values.get(index),apply);
            case 6->ui.choose(key,List.of("On","Off"),values.get(index),apply);
            case 8->ui.choose(key,List.of("Left","Center","Right"),values.get(index),apply);
            default->ui.edit(key,switch(index){
                case 0->"Separate lines with |";
                case 2->"12 to 300 at 1080p";
                case 3->"Hex RGB \u00b7 FFFFFF";
                case 5->"0 to 16";
                default->"0 to 100 percent";
            },values.get(index),apply);
        }
    }
}
