package dev.vclip.edit;

import dev.vclip.storage.*;
import dev.vclip.encoder.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import static org.junit.jupiter.api.Assertions.*;
import static dev.vclip.edit.Cut.*;

@EnabledIfEnvironmentVariable(named="VCLIP_EDIT_FFMPEG",matches=".+")
class MovieTest {
    @TempDir Path root;
    @Test void pressureRefusesExportThenRetrySucceeds()throws Exception{
        var budget = new java.util.concurrent.atomic.AtomicLong(300 * ExportMemory.MIB);
        var memory = new ExportMemory(budget::get);
        var profile = new MovieExport.Profile(320,180,30,3,128,false);
        var output = new AtomicReference<Path>();
        try(var job = new MovieExport(new dev.vclip.config.Settings(), memory)){
            job.start(tools,media,cut,profile,root,"retry after pressure",output::set);
            await(()->!job.running);
            var failed = job.items().getFirst();
            assertEquals(MovieExport.State.Failed,failed.state());
            assertTrue(failed.detail().contains("Low system memory"),failed.detail());
            assertNull(output.get());
            assertThrows(ExportMemory.Pressure.class,memory::during);
            budget.set(900 * ExportMemory.MIB);
            memory.during();
            memory.before(profile);
            assertThrows(ExportMemory.Pressure.class,()->memory.before(new MovieExport.Profile(3840,2160,60,40,128,true)));
            assertTrue(job.retry(failed.id()));
            await(()->!job.running);
            assertEquals(MovieExport.State.Completed,job.items().getFirst().state(),job.status);
            assertEquals(320,MediaInfo.probe(tools,output.get()).width());
        }
    }

    @Test void voiceWavImportsAtThePlayhead()throws Exception{
        Path audio=Files.createDirectory(root.resolve("audio")),wav=audio.resolve("test.wav");
        try(var file=new java.io.RandomAccessFile(wav.toFile(),"rw")){
            VoiceTake.checkpoint(file,0);
            for(int i=0;i<48000;i++)file.writeShort(0x0020);
            VoiceTake.checkpoint(file,48000);
        }
        var entries=SoundFiles.list(audio);
        var source=SoundFiles.probe(tools,entries.getFirst());
        assertEquals(SECOND,source.duration());
        var timeline=Cut.start(source,30);
        var p=timeline.parts().getFirst();
        assertEquals(2,p.lane());
        assertThrows(IllegalArgumentException.class,()->p.place(0,0));
        timeline=timeline.replace(0,p.place(2,SECOND));
        var store=new Projects(root);
        store.write("Voice",timeline,false);
        var restored=store.read("Voice");
        var args=new ArrayList<>(Composition.sound(tools,restored,Projects.resolve(restored,entries),0));
        Path out=root.resolve("voice.pcm");
        args.set(args.size()-1,out.toString());
        Processes.run(args,30);
        var samples=Files.readAllBytes(out);
        assertEquals(2*48000*4,samples.length);
        assertArrayEquals(new byte[48000*4],Arrays.copyOf(samples,48000*4));
        assertNotEquals(0,samples[72000*4+1]);
        var take=new VoiceTake();
        take.stop();
        assertThrows(java.io.InterruptedIOException.class,()->take.record(audio,"",SECOND));
    }
    @Test void compoundRoundTripAndMix()throws Exception{
        var timeline=cut.split(0,SECOND).split(1,SECOND*2);
        var grouped=Compound.create(timeline,Set.of(1,2));
        var scope=Compound.open(grouped,1);
        var view=scope.isolate(grouped);
        assertEquals(2*SECOND,view.duration());
        assertEquals(0,view.parts().getFirst().start());
        assertThrows(IllegalArgumentException.class,()->scope.embed(grouped,Compound.create(view,Set.of(0,1))));
        var history=new History(grouped);
        var changed=scope.embed(grouped,view.split(0,SECOND/2));
        history.apply(changed);history.step(true);assertEquals(grouped,history.current());
        history.step(false);assertEquals(changed,history.current());
        var store=new Projects(root);
        store.write("Compound",changed,false);
        var restored=store.read("Compound");
        assertEquals(3,restored.members(1).size());
        assertEquals(SECOND,Compound.open(restored,1).origin());
        assertEquals(cut.duration(),restored.duration());
        assertEquals(SECOND,restored.parts().get(1).offset());
        for(var source:List.of(restored,timeline)){
            var args=new ArrayList<>(Composition.sound(tools,source,Projects.resolve(source,media),0));
            Path out=root.resolve(source==restored?"compound.pcm":"original.pcm");
            args.set(args.size()-1,out.toString());
            Processes.run(args,30);
            assertEquals(3*48000*4,Files.size(out));
        }
    }
    @Test void trackTranslation()throws Exception{
        Path mov=root.resolve("tracking.mp4");
        Processes.run(List.of(tools.ffmpeg(),"-v","error","-f","lavfi","-i",
                "nullsrc=s=224x128:r=12:d=1,geq=lum='if(between(X-2*N,102,122)*between(Y,54,74),40+mod((X-2*N)*37+Y*13+(X-2*N)*Y,180),60)':cb=128:cr=128",
                "-c:v","libx264","-crf","10",mov.toString()),30);
        var entry=Storage.inspect(mov);
        var data=List.of(entry);
        var c=Cut.start(Source.from(entry,MediaInfo.probe(tools,mov)),30);
        for(boolean back:List.of(false,true)){
            var p=c.parts().getFirst().adjust(Param.MASK,1).adjust(Param.MASK_X,back?10:0);
            var task=new MaskTracker();
            var tracked=task.track(tools,data,c.replace(0,p),p,back);
            assertEquals(10,tracked.sample(Param.MASK_X,p.end()),2);
            assertEquals(0,tracked.sample(Param.MASK_X,0),2);
            assertEquals(100,task.percent);
            task.cancel();
            assertThrows(java.io.InterruptedIOException.class,()->task.track(tools,data,c.replace(0,p),p,back));
        }
    }
    Tools tools;
    List<Storage.Entry> media;
    Cut cut;
    @BeforeEach void movie()throws Exception{
        var exe=Path.of(System.getenv("VCLIP_EDIT_FFMPEG"));
        tools=new Tools(exe.toString(),exe.resolveSibling(exe.getFileName().toString().replace("ffmpeg","ffprobe")).toString());
        var source=root.resolve("studio sample.mp4");
        Processes.run(List.of(tools.ffmpeg(),"-v","error","-f","lavfi","-i","testsrc2=s=640x360:r=30",
                "-f","lavfi","-i","sine=frequency=440:sample_rate=48000","-t","3","-c:v","libx264","-c:a","aac",source.toString()),25);
        var entry=Storage.inspect(source);
        media=List.of(entry);
        cut=Cut.start(Source.from(entry,MediaInfo.probe(tools,source)),30);
    }
    @Test void queueSerializesRetriesAndKeepsDistinctFiles()throws Exception{
        var first=new java.util.concurrent.CountDownLatch(1);
        var unlock=new java.util.concurrent.CountDownLatch(1);
        var results=new java.util.concurrent.CopyOnWriteArrayList<Path>();
        var profile=new MovieExport.Profile(160,90,30,1,96,false);
        try(var jobs=new MovieExport()){
            jobs.start(tools,media,cut,profile,root,"same",out->{
                results.add(out);first.countDown();
                try{unlock.await(30,java.util.concurrent.TimeUnit.SECONDS);}
                catch(InterruptedException interrupted){Thread.currentThread().interrupt();}
            });
            assertTrue(first.await(45,java.util.concurrent.TimeUnit.SECONDS),jobs.status);
            for(String name:List.of("second","third","same"))
                jobs.start(tools,media,cut,profile,root,name,results::add);
            assertTrue(jobs.first(3));
            assertEquals(3,jobs.items().get(1).id());
            assertTrue(jobs.cancel(4));
            assertTrue(jobs.retry(4));
            unlock.countDown();
            long deadline=System.nanoTime()+90_000_000_000L;
            while(jobs.running&&System.nanoTime()<deadline)Thread.sleep(30);
            assertFalse(jobs.running);
            assertEquals(4,results.stream().distinct().count(),jobs.items().toString());
            assertTrue(results.get(1).getFileName().toString().startsWith("third"));
            assertTrue(results.get(2).getFileName().toString().startsWith("second"));
            assertEquals(1,jobs.items().stream().filter(j->j.state()==MovieExport.State.Cancelled).count());
            for(var out:results)assertEquals("h264",MediaInfo.probe(tools,out).codec());
        }finally{unlock.countDown();}
    }
    @Test void retimedInterpolationCreatesDistinctIntermediateFrames()throws Exception{
        Assumptions.assumeTrue(Interpolation.level(tools)==2,"FFmpeg lacks motion compensation");
        var unique=new HashSet<Integer>();
        var profile=new MovieExport.Profile(320,180,30,3,128,false);
        for(int mode=0;mode<=2;mode++){
            var part=cut.parts().getFirst().adjust(Param.SPEED,50).adjust(Param.INTERPOLATION,mode);
            var timeline=cut.replace(0,part);
            var result=new AtomicReference<Path>();
            try(var job=new MovieExport()){
                job.start(tools,media,timeline,profile,root,"slow"+mode,result::set);
                await(()->!job.running);
                assertNotNull(result.get(),job.status);
            }
            var info=MediaInfo.probe(tools,result.get());
            assertEquals(6,info.duration(),.04);assertTrue(info.audio());
            var sample=root.resolve("motion"+mode+".raw");
            Processes.run(List.of(tools.ffmpeg(),"-v","error","-xerror","-threads","1","-i",result.get().toString(),
                    "-vf","select=eq(n\\,15)","-frames:v","1","-pix_fmt","gray","-f","rawvideo",sample.toString()),20);
            assertEquals(320*180,Files.size(sample));
            unique.add(Arrays.hashCode(Files.readAllBytes(sample)));
        }
        assertEquals(3,unique.size());
    }
    private static int bright(java.awt.image.BufferedImage img){
        int count=0;
        for(int y=65;y<115;y++)for(int x=50;x<270;x++){
            int rgb=img.getRGB(x,y);
            if((rgb>>16&255)>200&&(rgb>>8&255)>200&&(rgb&255)>200)count++;
        }
        return count;
    }
    @Test void typewriterSeekMatchesBurnIn()throws Exception{
        Title title=new Title("TEST TEST","Monospaced",190,true,0xffffff,0,false,0,1,50,1800);
        var clip=new Part(title.source(),1,0,0,3*SECOND,Map.of());
        var sequence=cut.replace(-1,clip);
        var store=new Projects(root);
        store.write("Animated",sequence,false);
        assertEquals(sequence,store.read("Animated"));
        try(var job=new MovieExport();var player=new Monitor()){
            var done=new AtomicReference<Path>();
            job.start(tools,media,sequence,new MovieExport.Profile(320,180,30,3,128,false),root,"reveal",done::set);
            await(()->!job.running);
            assertNotNull(done.get(),job.status);
            int previous=-1;
            for(int ms:new int[]{0,950,2200}){
                var error=new AtomicReference<String>();
                player.request(tools,media,sequence,ms*SECOND/1000,320,false,error::set);
                await(()->!player.loading);
                assertNull(error.get());assertNotNull(player.frame);
                int seek=bright(player.frame.image());
                Path png=root.resolve("time"+ms+".png");
                Processes.run(List.of(tools.ffmpeg(),"-v","error","-xerror","-threads","1","-ss",""+ms/1000.,
                        "-i",done.get().toString(),"-frames:v","1",png.toString()),30);
                int saved=bright(javax.imageio.ImageIO.read(png.toFile()));
                assertEquals(seek,saved,Math.max(15,seek*.12),"Millis "+ms);
                assertTrue(ms==0?saved==0:saved>previous+100,"Millis "+ms+" bright pixels "+saved);
                previous=saved;
            }
        }
    }
    @Test void subtitleRoundTripAndBurnIn()throws Exception{
        Path input=root.resolve("input.srt");
        String cue="1\r\n00:00:00,250 --> 00:00:02,001\r\nVClip Studio\r\nTitle test\r\n";
        Files.writeString(input,"\ufeff"+cue);
        Cut captions=Subtitles.read(input,cut,1);
        assertEquals(30_000,captions.parts().getLast().start());
        var projects=new Projects(root);
        projects.write("Titles",captions,false);
        assertEquals(captions,projects.read("Titles"));
        assertEquals(captions,Subtitles.read(Subtitles.write(root,captions,1),cut,1));
        assertThrows(IllegalArgumentException.class,()->Subtitles.read(input,captions,1));
        Files.writeString(input,"invalid");
        assertThrows(java.io.IOException.class,()->Subtitles.read(input,cut,1));
        var profile=new MovieExport.Profile(320,180,30,3,128,false);
        var result=new AtomicReference<Path>();
        try(var job=new MovieExport()){
            job.start(tools,media,captions,profile,root,"titles",result::set);
            await(()->!job.running);
            assertNotNull(result.get(),job.status);
        }
        var info=MediaInfo.probe(tools,result.get());
        assertEquals(3,info.duration(),.04);assertTrue(info.audio());
        var frame=root.resolve("burn.png");
        Processes.run(List.of(tools.ffmpeg(),"-v","error","-xerror","-threads","1","-ss","1",
                "-i",result.get().toString(),"-frames:v","1",frame.toString()),30);
        var img=javax.imageio.ImageIO.read(frame.toFile());
        int white=0;
        for(int y=130;y<170;y++)for(int x=112;x<208;x++){
            int rgb=img.getRGB(x,y);
            if((rgb>>16&255)>215&&(rgb>>8&255)>215&&(rgb&255)>215)white++;
        }
        assertTrue(white>25,"Missing bright glyphs in the subtitle region: "+white);
    }
    @Test void savedMixerRoutesLeftAndSilencesMaster()throws Exception{
        var store=new Projects(root);
        var setup=cut.strip(0,-6,-100,true).master(-3);
        var linked=setup.track(0,new Track(false,false,false,true));
        assertEquals(setup.tracks().getFirst().db(),linked.tracks().getFirst().db());
        store.write("Mix",linked,false);
        var read=store.read("Mix");
        assertEquals(linked,read);
        for(int db:new int[]{-3,-60}){
            var request=read.master(db);
            var args=new ArrayList<>(Composition.sound(tools,request,Projects.resolve(request,media),0));
            Path out=root.resolve("levels"+db+".pcm");
            args.set(args.size()-1,out.toString());
            Processes.run(args,20);
            byte[] data=Files.readAllBytes(out);
            int left=0,right=0;
            for(int i=0;i+3<data.length;i+=4){
                left|=data[i]|data[i+1];right|=data[i+2]|data[i+3];
            }
            assertTrue(data.length>192000);assertEquals(0,right);
            assertEquals(db!=-60,left!=0);
        }
    }
    @Test void peaksComeFromSourceAudio()throws Exception{
        var source=cut.parts().getFirst().source();
        try(var waves=new Waveforms()){
            assertNull(waves.request(tools,media,source,true));
            await(()->waves.revision>0);
            var result=waves.request(tools,media,source,true);
            assertNull(result.failure(),result.failure());
            assertEquals(150,result.peaks().length);
            assertTrue(result.peak(SECOND,2*SECOND)>10);
            assertEquals(0,result.peak(3*SECOND,4*SECOND));
        }
        var stereo=new byte[3840*2];
        stereo[3843]=(byte)128;
        var peaks=Waveforms.decode(new java.io.ByteArrayInputStream(stereo),SECOND/25);
        assertEquals(0,peaks.peak(0,SECOND/50));
        assertEquals(255,peaks.peak(SECOND/50,SECOND/25));
    }
    private static void await(java.util.function.BooleanSupplier done)throws Exception{
        for(int i=0;i<6000&&!done.getAsBoolean();i++)Thread.sleep(20);
        assertTrue(done.getAsBoolean());
    }
    private Cut segmented(){
        var out=cut;
        for(int i=1;i<30;i++)out=out.split(i-1,i*SECOND/10);
        return out;
    }
    @Test void thousandCutPlaybackDeliveryAndCancellation()throws Exception{
        var source=cut.parts().getFirst().source();
        var profile=new MovieExport.Profile(160,90,30,2,128,false);
        var prefs=new dev.vclip.config.Settings();
        prefs.editorInputs=16;
        var store=new Projects(root);
        for(int count:new int[]{100,256,500,1000}){
            var parts=new ArrayList<Part>();
            for(int i=0;i<count;i++)
                parts.add(new Part(source,0,i*cut.frame(),i%60*cut.frame(),cut.frame(),Map.of()));
            var sequence=new Cut(1,30,cut.tracks(),parts,List.of(),profile);
            store.write(Projects.RECOVERY,sequence,true);
            var reopened=store.read(Projects.RECOVERY);
            assertEquals(sequence,reopened);
            try(var player=new Monitor();var job=new MovieExport(prefs)){
                var error=new AtomicReference<String>();
                player.request(tools,media,reopened,(count-6)*cut.frame(),320,true,error::set);
                await(()->!player.playing);
                assertNull(error.get());assertNotNull(player.frame);
                var out=new AtomicReference<Path>();
                job.start(tools,media,reopened,profile,root,"abort",out::set);
                await(()->job.status.startsWith("Encoding")||!job.running);
                job.cancel();await(()->!job.running);
                assertNull(out.get());assertEquals("Export cancelled",job.status);
                job.start(tools,media,reopened,profile,root,"cuts"+count,out::set);
                for(int n=0;n<2400&&job.running;n++)Thread.sleep(100);
                assertNotNull(out.get(),job.status);
                var info=MediaInfo.probe(tools,out.get());
                assertTrue(info.audio());assertEquals(count/30.,info.duration(),.04);
                var raw=root.resolve("frames"+count+".yuv");
                Processes.run(List.of(tools.ffmpeg(),"-v","error","-xerror","-threads","1","-i",out.get().toString(),
                        "-pix_fmt","yuv420p","-f","rawvideo",raw.toString(),"-map","0:a","-f","null","-"),45);
                assertEquals((long)count*160*90*3/2,Files.size(raw));
            }
        }
    }
    @Test void batchPlaybackAndExport()throws Exception{
        var large=segmented();
        var store=new Projects(root);
        store.write("many",large,false);
        assertEquals(large,store.read("many"));
        try(var player=new Monitor();var job=new MovieExport()){
            var error=new AtomicReference<String>();
            player.request(tools,media,large,0,320,true,error::set);
            await(()->!player.playing);
            assertNull(error.get());
            assertEquals(3*SECOND-SECOND/24,player.frame.time());
            var out=new AtomicReference<Path>();
            job.start(tools,media,large,new MovieExport.Profile(320,180,30,2,128,false),root,"many",out::set);
            await(()->!job.running);
            assertNotNull(out.get(),job.status);
            var info=MediaInfo.probe(tools,out.get());
            assertTrue(info.audio());assertEquals(3,info.duration(),.03);
            var raw=root.resolve("frames.yuv");
            Processes.run(List.of(tools.ffmpeg(),"-v","error","-xerror","-i",out.get().toString(),
                    "-pix_fmt","yuv420p","-f","rawvideo",raw.toString(),"-map","0:a","-f","null","-"),25);
            assertEquals(90L*320*180*3/2,Files.size(raw));
            try(var files=Files.list(root)){assertFalse(files.anyMatch(p->p.toString().endsWith(".pcm")));}
        }
    }
    @Test void compositePlaybackAndExport()throws Exception{
        var first=cut.parts().getFirst();
        var upper=first.range(0,SECOND).place(1,SECOND).adjust(Param.SCALE,50)
                .adjust(Param.ROTATE,1).adjust(Param.BRIGHTNESS,25).adjust(Param.FADE_IN,350);
        var audio=first.range(0,SECOND).place(2,SECOND).adjust(Param.VOLUME,30).adjust(Param.SPEED,50);
        cut=cut.split(0,SECOND).replace(-1,upper,audio);
        try(var player=new Monitor();var job=new MovieExport()){
            var error=new AtomicReference<String>();
            player.request(tools,media,cut,SECOND,320,false,error::set);
            await(()->!player.loading);
            assertNull(error.get());assertNotNull(player.frame);
            assertEquals(SECOND,player.frame.time());assertEquals(320,player.frame.image().getWidth());
            player.request(tools,media,cut,2*SECOND,320,true,error::set);
            await(()->!player.playing);
            assertNull(error.get());assertTrue(player.frame.time()>2*SECOND);
            var done=new AtomicReference<Path>();
            job.start(tools,media,cut,new MovieExport.Profile(640,360,30,2,128,false),root,"studio sample",done::set);
            await(()->!job.running);
            assertNotNull(done.get(),job.status);
            assertNotEquals(media.getFirst().path(),done.get());
            var info=MediaInfo.probe(tools,done.get());
            assertTrue(info.audio());assertEquals(3,info.duration(),.05);
            Processes.run(List.of(tools.ffmpeg(),"-v","error","-xerror","-i",done.get().toString(),"-f","null","-"),20);
        }
    }
    @Test void twoMaskCoverageSurvivesReopenSeekAndBurnIn()throws Exception{
        var image=new java.awt.image.BufferedImage(320,180,java.awt.image.BufferedImage.TYPE_INT_RGB);
        var draw=image.createGraphics();
        try{draw.setColor(java.awt.Color.WHITE);draw.fillRect(0,0,320,180);}finally{draw.dispose();}
        var entry=Catalog.inspect(dev.vclip.media.Pictures.save(image,root,"mask field",0));
        media=List.of(entry);
        var source=Source.from(entry,new MediaInfo("image",320,180,0,false,0));
        var part=new Part(source,0,0,0,SECOND,Map.of(Param.MASK,1,Param.MASK_X,-15,Param.MASK_W,50,
                Param.MASK_B,2,Param.B_W,50,Param.B_FEATHER,8))
                .key(Param.B_X,0,10,Curve.Linear).key(Param.B_X,SECOND-1,20,Curve.Linear);
        var profile=new MovieExport.Profile(320,180,30,2,128,false);
        var store=new Projects(root);
        for(int mode=0;mode<3;mode++){
            var edit=new Cut(1,30,cut.tracks(),List.of(part.adjust(Param.MASK_MIX,mode)),List.of(),profile);
            store.write(Projects.RECOVERY,edit,true);
            var restored=store.read(Projects.RECOVERY);
            assertEquals(edit,restored);
            try(var player=new Monitor();var job=new MovieExport()){
                var error=new AtomicReference<String>();
                player.request(tools,media,restored,SECOND/2,320,false,error::set);
                await(()->!player.loading);
                assertNull(error.get());assertNotNull(player.frame);
                checkCoverage(player.frame.image(),mode);
                var out=new AtomicReference<Path>();
                job.start(tools,media,restored,profile,root,"matte "+mode,out::set);
                await(()->!job.running);
                assertNotNull(out.get(),job.status);
                Path file=root.resolve("decoded"+mode+".png");
                Processes.run(List.of(tools.ffmpeg(),"-v","error","-xerror","-ss","0.5","-i",out.get().toString(),
                        "-frames:v","1","-threads","1",file.toString()),20);
                checkCoverage(javax.imageio.ImageIO.read(file.toFile()),mode);
            }
        }
    }
    private static void checkCoverage(java.awt.image.BufferedImage image,int mode){
        int[] x={8,80,160,240};
        boolean[] expected={false,mode!=0,mode!=2,mode==1};
        for(int i=0;i<x.length;i++){
            int value=image.getRGB(x[i],90)&255;
            assertTrue(expected[i]?value>225:value<30,"Mode "+mode+" x="+x[i]+" measured="+value);
        }
    }
    @Test void pictureLayerPreservesTransparencyOnSeekAndExport()throws Exception{
        var image=new java.awt.image.BufferedImage(320,180,java.awt.image.BufferedImage.TYPE_INT_ARGB);
        var g=image.createGraphics();
        try{g.setColor(java.awt.Color.MAGENTA);g.fillRect(120,60,80,60);}finally{g.dispose();}
        var file=dev.vclip.media.Pictures.save(image,root,"transparent title",0);
        var still=Catalog.inspect(file);
        media=List.of(media.getFirst(),still);
        var source=Source.from(still,new MediaInfo("image",320,180,0,false,0));
        cut=cut.replace(-1,new Part(source,1,SECOND,0,SECOND,Map.of()));
        try(var job=new MovieExport();var player=new Monitor()){
            var error=new AtomicReference<String>();
            player.request(tools,media,cut,SECOND*3/2,320,false,error::set);
            await(()->!player.loading);assertNull(error.get());assertNotNull(player.frame);
            var center=new java.awt.Color(player.frame.image().getRGB(160,90));
            assertTrue(center.getRed()>200&&center.getBlue()>200&&center.getGreen()<55,center.toString());
            var edge=new java.awt.Color(player.frame.image().getRGB(40,90));
            assertTrue(edge.getRed()+edge.getGreen()+edge.getBlue()>120,edge.toString());
            var done=new AtomicReference<Path>();
            job.start(tools,media,cut,new MovieExport.Profile(320,180,30,2,128,false),root,"with graphics",done::set);
            await(()->!job.running);
            assertNotNull(done.get(),job.status);
            assertEquals(3,MediaInfo.probe(tools,done.get()).duration(),.05);
            var render=new ProcessBuilder(tools.ffmpeg(),"-v","error","-ss","1.6","-i",done.get().toString(),
                    "-vf","crop=2:2:160:90","-frames:v","1","-pix_fmt","rgb24","-f","rawvideo","pipe:1").start();
            try{
                assertTrue(render.waitFor(8,java.util.concurrent.TimeUnit.SECONDS));
                var pixels=render.getInputStream().readNBytes(12);
                assertEquals(12,pixels.length);
                assertTrue((pixels[0]&255)>200&&(pixels[2]&255)>200&&(pixels[1]&255)<55);
            }finally{render.toHandle().destroyForcibly();}
        }
    }
    @Test void proxyIsSessionLocal()throws Exception{
        var player=new Monitor();
        var message=new AtomicReference<String>();
        try{
            var source=cut.parts().getFirst().source();
            player.prepare(tools,media,source,320,message::set);
            await(()->!player.building);
            assertEquals(source,player.cached,message.get());
            player.request(tools,media,cut,SECOND,320,false,message::set);
            await(()->!player.loading);
            assertNotNull(player.frame,message.get());
            assertEquals(media.getFirst().path(),Projects.resolve(cut,media).get(source));
            player.prepare(tools,media,source,640,message::set);
            player.stop();
            assertFalse(player.building);
        }finally{player.close();}
        await(()->player.cached==null);
        assertEquals(media.getFirst(),Storage.inspect(media.getFirst().path()));
    }
    @Test void lookSurvivesEditingPreviewAndDelivery()throws Exception{
        var input=Files.createTempFile(Luts.inbox(),"look-", ".cube");
        Luts.Look look=null;
        try(var player=new Monitor();var job=new MovieExport()){
            Files.writeString(input,LutsTest.BLACK);
            look=Luts.install(input);
            var part=cut.parts().getFirst().withLook(look).range(0,SECOND);
            var project=cut.replace(0,part).split(0,SECOND/2);
            assertEquals(look,project.parts().getLast().look());
            assertNull(Grade.reset(part).look());
            var store=new Projects(root);
            store.write("Look",project,false);
            project=store.read("Look");
            assertEquals(look,project.join(0).parts().getFirst().look());
            var error=new AtomicReference<String>();
            player.request(tools,media,project,0,320,false,error::set);
            await(()->!player.loading);
            assertNull(error.get());
            assertEquals(0,player.frame.image().getRGB(150,80)&0xffffff);
            var done=new AtomicReference<Path>();
            job.start(tools,media,project,new MovieExport.Profile(320,180,30,4,128,false),root,"look",done::set);
            await(()->!job.running);
            assertNotNull(done.get(),job.status);
            var png=root.resolve("look.png");
            Processes.run(List.of(tools.ffmpeg(),"-v","error","-xerror","-i",done.get().toString(),
                "-frames:v","1",png.toString()),15);
            assertEquals(0,javax.imageio.ImageIO.read(png.toFile()).getRGB(150,80)&0xffffff);
        }finally{
            Files.deleteIfExists(input);
            if(look!=null)Files.deleteIfExists(look.path());
        }
    }
    @Test void texturePassChangesVideo()throws Exception{
        var first=cut.parts().getFirst().range(0,SECOND);
        var layer=first.place(1,0).adjust(Param.GLOW,65).adjust(Param.GRAIN,9).adjust(Param.SHAKE,4)
                .adjust(Param.BACKDROP,12).adjust(Param.NOISE,12).adjust(Param.RGB_SHIFT,8)
                .adjust(Param.TRAILS,3).adjust(Param.SCALE,75);
        cut=cut.replace(0,first).replace(-1,layer);
        try(var player=new Monitor();var job=new MovieExport()){
            var error=new AtomicReference<String>();
            player.request(tools,media,cut,0,320,false,error::set);
            await(()->!player.loading);
            assertNull(error.get());assertNotNull(player.frame);
            var done=new AtomicReference<Path>();
            job.start(tools,media,cut,new MovieExport.Profile(320,180,30,4,128,false),root,"effect",done::set);
            await(()->!job.running);
            assertNotNull(done.get(),job.status);
            var effect=root.resolve("effects.raw");
            Processes.run(List.of(tools.ffmpeg(),"-v","error","-xerror","-i",done.get().toString(),
                    "-pix_fmt","rgb24","-f","rawvideo",effect.toString()),15);
            byte[] raw=Files.readAllBytes(effect);
            assertEquals(320*180*3*30,raw.length);
            var rendered=player.frame.image();
            player.request(tools,media,cut.remove(Set.of(1)),0,320,false,error::set);
            await(()->!player.loading);
            assertNull(error.get());
            long delta=0,loss=0;
            for(int y=0;y<180;y++)for(int x=0;x<320;x++)for(int channel=0;channel<3;channel++){
                int shift=16-channel*8,value=(rendered.getRGB(x,y)>>shift)&255;
                delta+=Math.abs(value-((player.frame.image().getRGB(x,y)>>shift)&255));
                loss+=Math.abs(value-(raw[(320*y+x)*3+channel]&255));
            }
            assertTrue(delta>320*180*3*8);
            assertTrue(loss<320*180*3*8);
        }
    }
    @Test void previewGradeMatchesDecodedExport()throws Exception{
        var p=cut.parts().getFirst().range(0,SECOND);
        var source=cut.replace(0,p);
        var graded=p.adjust(Param.LIFT,12).adjust(Param.GAIN,110).adjust(Param.OFFSET,-5)
                .adjust(Param.RED_MID,85).adjust(Param.BLUE_HIGH,60).adjust(Param.BLACKS,-20)
                .adjust(Param.WHITES,-15).adjust(Param.PIVOT,25).adjust(Param.CONTRAST,120)
                .adjust(Param.LOW_AMOUNT,20).adjust(Param.MID_ANGLE,120).adjust(Param.MID_AMOUNT,18)
                .adjust(Param.HIGH_AMOUNT,35).adjust(Param.RED_HUE,22).adjust(Param.GREEN_SAT,-70);
        var project=source.replace(0,graded);
        assertEquals(source,Grade.bypass(project,0));
        assertEquals(80,Grade.reset(graded.adjust(Param.SCALE,80)).value(Param.SCALE));
        var store=new Projects(root);
        store.write("Grade",project,false);
        assertEquals(project,store.read("Grade"));
        try(var player=new Monitor();var job=new MovieExport()){
            var error=new AtomicReference<String>();
            player.request(tools,media,source,0,320,false,error::set);
            await(()->!player.loading);
            assertNull(error.get());
            var before=player.frame.image();
            player.request(tools,media,project,0,320,false,error::set);
            await(()->!player.loading);
            assertNull(error.get());
            var after=player.frame.image();
            var done=new AtomicReference<Path>();
            job.start(tools,media,project,new MovieExport.Profile(320,180,30,4,128,false),root,"grade",done::set);
            await(()->!job.running);
            assertNotNull(done.get(),job.status);
            var png=root.resolve("grade.png");
            Processes.run(List.of(tools.ffmpeg(),"-v","error","-xerror","-i",done.get().toString(),
                "-frames:v","1",png.toString()),15);
            var decoded=javax.imageio.ImageIO.read(png.toFile());
            long difference=0,loss=0;
            for(int y=0;y<180;y++)for(int x=0;x<320;x++)for(int n=0;n<=16;n+=8){
                int value=(after.getRGB(x,y)>>n)&255;
                difference+=Math.abs(value-((before.getRGB(x,y)>>n)&255));
                loss+=Math.abs(value-((decoded.getRGB(x,y)>>n)&255));
            }
            double samples=320*180*3;
            System.out.printf("Grade change %.2f, encode error %.2f%n",difference/samples,loss/samples);
            assertTrue(difference/samples>12);
            assertTrue(loss/samples<6);
        }
    }
    @Test void stackedGradeAndAudioProcessRealMedia()throws Exception{
        var part=cut.parts().getFirst();
        for(var k:List.of(Param.EXPOSURE,Param.HUE,Param.TEMPERATURE,Param.TINT,Param.SHADOWS,Param.HIGHLIGHTS,
                Param.RED,Param.GREEN,Param.BLUE,Param.OPACITY,Param.GRAIN,Param.PIXEL_SIZE,Param.DISTORTION,
                Param.BASS,Param.MID,Param.TREBLE,Param.COMPRESSOR,Param.ECHO,Param.GATE,Param.PAN,Param.NOISE_REDUCTION))
            part=part.adjust(k,Math.min(8,k.max));
        cut=cut.moreTracks().replace(0,part.place(4,0));
        var graph=Composition.build(tools,cut,Projects.resolve(cut,media),320,180,30,0,false,false);
        Collections.addAll(graph,"-f","null","-");
        Processes.run(graph,20);
    }
    @Test void automationSurvivesEditsAndChangesPixels()throws Exception{
        var part=cut.parts().getFirst().key(Param.X,0,0,Curve.EaseIn).key(Param.X,SECOND,100,Curve.Linear)
            .key(Param.VOLUME,0,100,Curve.EaseOut).key(Param.VOLUME,SECOND,0,Curve.Linear);
        cut=cut.replace(0,part);
        assertEquals(cut,cut.split(0,SECOND/2).join(0));
        var store=new Projects(root);
        store.write("Keys",cut,false);
        assertEquals(cut,store.read("Keys"));
        try(var player=new Monitor()){
            var error=new AtomicReference<String>();
            for(long t:List.of(0L,SECOND)){
                player.request(tools,media,cut,t,320,false,error::set);
                await(()->!player.loading);
                assertNull(error.get());
                var img=player.frame.image();
                int bright=0;
                for(int x=0;x<320;x++)if((img.getRGB(x,110)&0xffffff)>0x101010)bright++;
                assertEquals(t==0,bright>20);
            }
        }
        var graph=Composition.build(tools,cut,Projects.resolve(cut,media),320,180,30,0,false,false);
        Collections.addAll(graph,"-f","null","-");
        Processes.run(graph,20);
    }
    @Test void deliveryRoundTripAndDecode()throws Exception{
        var store=new Projects(root);
        for(var codec:MovieExport.Codec.values()){
            var p=new MovieExport.Profile(320,180,25,1,128,false,codec);
            var project=cut.replace(0,cut.parts().getFirst().range(0,SECOND)).delivery(p).mark(SECOND);
            store.write("Delivery",project,true);
            assertEquals(p,store.read("Delivery").output());
            try(var job=new MovieExport()){
                var done=new AtomicReference<Path>();
                job.start(tools,media,project,p,root,"delivery",done::set);
                await(()->!job.running);
                assertNotNull(done.get(),job.status);
                assertEquals(codec.stream,MediaInfo.probe(tools,done.get()).codec());
                Processes.run(List.of(tools.ffmpeg(),"-v","error","-xerror","-i",done.get().toString(),"-f","null","-"),20);
            }
        }
    }
    @Test void timedStripMetersRespectSeekGainMuteAndDoNotChangeMix()throws Exception{
        assertTrue(TrackLevels.supported(tools.ffmpeg()));
        var first=cut.parts().getFirst();
        var layered=cut.replace(-1,first.range(0,SECOND).place(2,SECOND),first.place(3,0))
                .strip(2,-12,0,false).track(3,new Track(false,false,true,false));
        var paths=Projects.resolve(layered,media);
        long start=SECOND/2;
        var spans=Span.plan(layered,start,30,8,false);
        var levels=new TrackLevels(layered.tracks().size(),start);
        byte[] reference;
        try(var stream=new BatchStream(tools,layered,paths,spans,0,0,30,true,false,true,false)){
            reference=stream.readAllBytes();
        }
        try(var stream=new BatchStream(tools,layered,paths,spans,0,0,30,true,false,true,false).meter(levels)){
            assertArrayEquals(reference,stream.readAllBytes());
        }
        assertEquals(0,levels.peak(2,12000,1));
        assertEquals(0,levels.peak(3,48000,1));
        float base=levels.peak(0,48000,1);
        assertTrue(base>.05,"Missing first strip peak");
        assertEquals(.25,levels.peak(2,48000,1)/base,.035);
        assertEquals(0,levels.peak(2,96000,1));
        assertEquals(0,levels.peak(0,48000+256*2400,1),"Stale ring slot must not repeat");
    }
    @Test void audioSeekAndMute()throws Exception{
        var paths=Projects.resolve(cut,media);
        var args=Composition.sound(tools,cut,paths,SECOND);
        var child=new ProcessBuilder(args).redirectError(ProcessBuilder.Redirect.INHERIT).start();
        try{
            byte[] bytes=child.getInputStream().readNBytes(500000);
            assertTrue(child.waitFor(10,java.util.concurrent.TimeUnit.SECONDS));
            assertEquals(0,child.exitValue());
            assertEquals(2*48000*4,bytes.length);
            int peak=0;
            for(int i=1;i<bytes.length;i+=2)peak=Math.max(peak,Math.abs((int)bytes[i]));
            assertTrue(peak>1);
        }finally{child.toHandle().destroyForcibly();}
        assertTrue(Composition.sound(tools,cut.track(0,new Track(false,false,true,false)),paths,0).isEmpty());
    }
    @Test void silentBatchesKeepExactSampleCount()throws Exception{
        var base=segmented();
        for(int i=0;i<8;i++)base=base.replace(i,base.parts().get(i).adjust(Param.VOLUME,0));
        try(var input=new BatchStream(tools,base,Projects.resolve(base,media),Span.plan(base,0,30,8,false),
                0,0,30,true,false,false,true)){
            byte[] pcm=input.readAllBytes();
            assertEquals(3*48000*4,pcm.length);
            int silent=38400*4;
            assertArrayEquals(new byte[silent],Arrays.copyOf(pcm,silent));
            assertFalse(Arrays.equals(new byte[silent],Arrays.copyOfRange(pcm,silent,silent*2)));
        }
    }
    @Test void cancelBatchedExport()throws Exception{
        try(var job=new MovieExport()){
            var done=new AtomicReference<Path>();
            job.start(tools,media,segmented(),new MovieExport.Profile(1280,720,60,8,128,false),root,"cancel",done::set);
            await(()->job.status.startsWith("Encoding")||!job.running);
            Thread.sleep(150);
            job.cancel();await(()->!job.running);
            assertNull(done.get());assertEquals("Export cancelled",job.status);
            try(var files=Files.list(root)){assertEquals(1,files.count());}
        }
    }
    @Test void cancelWhileEncoding()throws Exception{
        try(var job=new MovieExport()){
            var done=new AtomicReference<Path>();
            job.start(tools,media,cut,new MovieExport.Profile(1920,1080,60,12,160,false),root,"cancel",done::set);
            await(()->job.status.startsWith("Encoding")||!job.running);
            Thread.sleep(90);
            job.cancel();await(()->!job.running);
            assertNull(done.get());assertEquals("Export cancelled",job.status);
            try(var files=Files.list(root)){assertEquals(1,files.count());}
        }
    }
}
