package dev.vclip.edit;

import dev.vclip.encoder.*;
import dev.vclip.storage.*;
import java.io.*;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.TimeUnit;
import static dev.vclip.edit.Cut.*;
import static dev.vclip.edit.Cut.Param.*;

/** Translation tracker. Match the selected centre patch against adjacent grayscale frames.
 * Decode in short windows so a backward pass never needs a whole clip in RAM. */
public final class MaskTracker {
    private static final int W=224,H=128,RATE=12;
    private static final long STEP=SECOND/RATE;
    private volatile Process decoder;
    private volatile boolean cancelled;
    public volatile int percent;
    private record Point(long at,int x,int y){}
    public void cancel(){
        cancelled=true;
        var process=decoder;
        if(process!=null)process.toHandle().destroyForcibly();
    }
    private void check()throws InterruptedIOException{
        if(cancelled||Thread.currentThread().isInterrupted())throw new InterruptedIOException("Tracking cancelled");
    }
    public boolean cancelled(){return cancelled;}

    Part track(Tools tools,List<Storage.Entry> entries,Cut cut,Part part,boolean backwards)throws Exception{
        check();
        if(!video(part.lane())||part.value(MASK)==0||part.held()||part.source().title()!=null)
            throw new IOException("Choose a moving video layer with a mask");
        if(part.ramped()||part.reversed()||part.value(SPEED)!=100||part.value(CROP)!=0||
                part.value(ROTATE)!=0||part.value(FLIP_X)!=0||part.value(FLIP_Y)!=0)
            throw new IOException("Track before retiming, cropping, flipping or turning the video");
        Path path=Projects.resolve(cut,entries).get(part.source());
        if(path==null||Catalog.still(path))throw new IOException("Select a video");
        long start=part.start(),end=part.end(),anchor=backwards?end:start;
        int x=(int)Math.round(W*(.5+part.sampleValue(MASK_X,anchor)/100));
        int y=(int)Math.round(H*(.5+part.sampleValue(MASK_Y,anchor)/100));
        int r=Math.min(9,Math.min(W*part.sample(MASK_W,anchor),H*part.sample(MASK_H,anchor))/200);
        if(r<3||x<r||x>=W-r||y<r||y>=H-r)throw new IOException("Centre a larger mask on a visible, textured feature");
        var points=new ArrayList<Point>();
        byte[] previous=null,frame=new byte[W*H];
        long cursor=anchor;
        while(backwards?cursor>start:cursor<end){
            check();
            long from=backwards?Math.max(start,cursor-6*SECOND):cursor;
            long to=backwards?cursor:Math.min(end,cursor+6*SECOND);
            var args=List.of(tools.ffmpeg(),"-nostdin","-v","error","-xerror","-filter_threads","1","-threads","1",
                    "-protocol_whitelist","file","-ss",Composition.seconds(part.offset()+from-start),"-t",Composition.seconds(to-from),
                    "-f","mov","-i",path.toString(),"-an","-vf","scale="+W+":"+H+",format=gray,fps="+RATE+(backwards?",reverse":""),
                    "-threads","1","-f","rawvideo","pipe:1");
            Process child=new ProcessBuilder(args).start();
            decoder=child;
            var tail=new Processes.Tail();
            var drain=Processes.drain(child.getErrorStream(),tail);
            long count=0;
            try(var input=child.getInputStream()){
                check();
                JobPriority.background(child,true);
                while(true){
                    int n=input.readNBytes(frame,0,frame.length);
                    check();
                    if(n==0)break;
                    if(n!=frame.length)throw new EOFException("Incomplete tracking frame");
                    if(previous!=null){
                        int pos=locate(previous,frame,x,y,r);
                        y=pos/W;x=pos%W;
                    }
                    long tick=backwards?Math.max(from,to-(count+1)*STEP):Math.min(to-1,from+count*STEP);
                    points.add(new Point(tick,(int)Math.round(100.*x/W-50),(int)Math.round(100.*y/H-50)));
                    count++;
                    percent=(int)(Math.abs(tick-anchor)*100/part.length());
                    byte[] swap=previous;previous=frame;frame=swap==null?new byte[W*H]:swap;
                }
                if(!child.waitFor(5,TimeUnit.SECONDS)||child.exitValue()!=0){
                    drain.join(300);throw new IOException("Tracking decoder failed \u00b7 "+tail);
                }
            }finally{
                if(child.isAlive())child.toHandle().destroyForcibly();
                decoder=null;
            }
            cursor=backwards?from:to;
        }
        check();
        if(points.size()<2)throw new IOException("Select at least two tracking frames");
        if(backwards)Collections.reverse(points);
        percent=100;
        // Keep the points with largest interpolation error. Do not silently flatten complex motion.
        var keys=new TreeSet<>(List.of(0,points.size()-1));
        while(true){
            int worst=-1;double error=1;
            for(int lo=0;lo<points.size()-1;){
                int hi=keys.higher(lo);
                Point a=points.get(lo),b=points.get(hi);
                for(int i=lo+1;i<hi;i++){
                    Point q=points.get(i);
                    double t=(double)(q.at-a.at)/(b.at-a.at);
                    double distance=Math.hypot(q.x-a.x-t*(b.x-a.x),q.y-a.y-t*(b.y-a.y));
                    if(distance>error){error=distance;worst=i;}
                }
                lo=hi;
            }
            if(worst==-1)break;
            if(keys.size()>=16)throw new IOException("Motion exceeds the 16-point curve budget \u00b7 split the clip and retry");
            keys.add(worst);
        }
        Part out=part.clear(MASK_X).clear(MASK_Y);
        for(int i:keys){
            var q=points.get(i);
            out=out.key(MASK_X,q.at,q.x,Curve.Linear).key(MASK_Y,q.at,q.y,Curve.Linear);
        }
        return out;
    }

    static int locate(byte[] prev,byte[] frame,int x,int y,int r)throws IOException{
        int samples=(2*r+1)*(2*r+1),sum=0,sq=0;
        for(int j=-r;j<=r;j++)for(int i=-r;i<=r;i++){
            int a=prev[(y+j)*W+x+i]&255;sum+=a;sq+=a*a;
        }
        if(sq-(double)sum*sum/samples<16*samples)throw new IOException("Mask centre lost detail \u00b7 select a higher contrast patch");
        long best=Long.MAX_VALUE;
        int position=0;
        for(int v=Math.max(r,y-10);v<=Math.min(H-r-1,y+10);v++)
            for(int u=Math.max(r,x-14);u<=Math.min(W-r-1,x+14);u++){
                long score=(long)(Math.abs(v-y)+Math.abs(u-x))*samples;
                for(int j=-r;j<=r&&score<best;j++)for(int i=-r;i<=r;i++){
                    int diff=(prev[(y+j)*W+x+i]&255)-(frame[(v+j)*W+u+i]&255);
                    score+=diff*diff;
                }
                if(score<best){best=score;position=v*W+u;}
            }
        if(best>1600L*samples)throw new IOException("Tracking lost the region \u00b7 split or correct the mask manually");
        return position;
    }
}
