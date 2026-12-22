package dev.vclip.audio;

/** Sample indices use the same pause-adjusted monotonic origin as video. */
public final class PcmRing {
    private final short[] data;
    private long begin, end;
    private boolean ready;
    public PcmRing(int capacity) { data = new short[capacity]; }

    public synchronized void write(byte[] pcm, int bytes, long at) {
        if (!ready || Math.abs(end-at)>4800) {
            if (!ready || at<end || at-end>data.length) begin=at;
            else for (long n=end;n<at;n++) data[Math.floorMod(n,data.length)]=0;
            end=at;
            ready=true;
        }
        for(int i=0;i+1<bytes;i+=2) data[Math.floorMod(end++,data.length)]=(short)((pcm[i]&255)|(pcm[i+1]<<8));
        begin=Math.max(begin,end-data.length);
    }
    public synchronized boolean mix(byte[] dest,long start,int gain) {
        long from=Math.max(start,begin), to=Math.min(end,start+dest.length/2);
        for(long n=from;n<to;n++){
            int i=(int)(n-start)*2;
            int sample=(short)((dest[i]&255)|(dest[i+1]<<8)) + data[Math.floorMod(n,data.length)]*gain/100;
            int val=Math.clamp(sample,Short.MIN_VALUE,Short.MAX_VALUE);
            dest[i]=(byte)val;
            dest[i+1]=(byte)(val>>8);
        }
        return ready && to>from;
    }
}
