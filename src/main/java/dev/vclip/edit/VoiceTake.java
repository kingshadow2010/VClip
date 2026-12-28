package dev.vclip.edit;

import dev.vclip.audio.AudioHistory;
import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.util.UUID;

/** Mono signed 48 kHz. Keep the last committed WAV header recoverable across a forced exit. */
final class VoiceTake {
    private static final int RATE=48000;
    private volatile boolean stop;
    volatile int peak;
    volatile long samples;
    void stop(){stop=true;}
    String meter(){
        return "MIC   "+samples/RATE+" s     "+(peak==0?"silent":Math.round(20*Math.log10(peak/32768.))+" dBFS")
                +(peak>=32760?"   Clip":"")+"    ·    Click to stop";
    }
    static void checkpoint(RandomAccessFile wav,long samples)throws IOException{
        int bytes=Math.toIntExact(samples*2);
        var header=ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);
        header.putInt(0x46464952).putInt(bytes+36).putInt(0x45564157).putInt(0x20746d66).putInt(16)
                .putShort((short)1).putShort((short)1).putInt(RATE).putInt(RATE*2).putShort((short)2)
                .putShort((short)16).putInt(0x61746164).putInt(bytes);
        wav.seek(0);
        wav.write(header.array());
        wav.seek(44L+bytes);
    }
    Path record(Path dir,String device,long ticks)throws Exception{
        if(stop)throw new InterruptedIOException("Voice-over cancelled");
        Files.createDirectories(dir);
        var id="Voice "+UUID.randomUUID();
        var temp=Files.createFile(dir.resolve(id+".partial"));
        long max=Math.min(ticks*RATE/Cut.SECOND,(Integer.MAX_VALUE-44L)/2);
        long next=RATE;
        try{
            if(stop)throw new InterruptedIOException("Voice-over cancelled");
            try(var wav=new RandomAccessFile(temp.toFile(),"rw");var input=AudioHistory.openMicrophone(device)){
                checkpoint(wav,0);
                byte[] bytes=new byte[1920];
                long last=System.nanoTime();
                while(!stop&&samples<max){
                    int n=(int)Math.min(Math.min(input.available(),bytes.length),2*(max-samples))&~1;
                    if(n<2){
                        if(!input.isOpen()||System.nanoTime()-last>3_000_000_000L)
                            throw new IOException("Microphone stopped delivering samples");
                        Thread.sleep(5);
                        continue;
                    }
                    int count=input.read(bytes,0,n);
                    if(count<=0)throw new IOException("Microphone disconnected");
                    last=System.nanoTime();
                    int level=peak*9/10;
                    for(int i=0;i<count;i+=2)level=Math.max(level,Math.abs((bytes[i]&255)|(bytes[i+1]<<8)));
                    peak=level;
                    wav.write(bytes,0,count);
                    samples+=count/2;
                    if(samples>=next){
                        checkpoint(wav,samples);next=samples+RATE;
                        if(Files.getFileStore(temp).getUsableSpace()<16L*1024*1024)throw new IOException("Disk almost full");
                    }
                }
                checkpoint(wav,samples);
            }
            if(samples==0)throw new IOException("No microphone samples received");
            return Files.move(temp,dir.resolve(id+".wav"));
        }catch(Exception error){
            if(samples==0)Files.deleteIfExists(temp);
            else throw new IOException(error.getMessage()+" · Recoverable take in "+temp,error);
            throw error;
        }
    }
}
