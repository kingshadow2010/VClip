package dev.vclip.audio;

import com.sun.jna.*;
import com.sun.jna.platform.win32.Guid.*;
import com.sun.jna.platform.win32.Ole32;
import com.sun.jna.ptr.*;
import java.util.function.BooleanSupplier;

/** WASAPI shared loopback. Own every COM interface on the audio worker. */
final class WindowsPlayback {
    private static final int LOOPBACK = 0x20000, AUTO_CONVERT = 0x80000000, SILENT = 2;
    private static final String ENUMERATOR = "{A95664D2-9614-4F35-A746-DE8DB63617E6}";
    private static final String CLIENT = "{1CB9AD4C-DBFA-4c32-B178-C2F568A703B2}";
    private static final String CAPTURE = "{C8ADBD64-E71E-48a0-A4DE-185C395CD317}";

    interface Sink { void write(byte[] pcm,int bytes,long firstNano); }

    private static void check(int hr,String stage) {
        if (hr < 0) throw new IllegalStateException(stage+" failed (0x"+Integer.toHexString(hr)+")");
    }
    // COM method slots include the three IUnknown methods.
    private record Com(Pointer ptr) implements AutoCloseable {
        int invoke(int slot, Object... args) {
            Object[] call = new Object[args.length+1];
            call[0]=ptr;
            System.arraycopy(args,0,call,1,args.length);
            Pointer method=ptr.getPointer(0).getPointer((long)slot*Native.POINTER_SIZE);
            return Function.getFunction(method,Function.ALT_CONVENTION).invokeInt(call);
        }
        @Override public void close(){ invoke(2); }
    }

    static void run(BooleanSupplier stop, Sink sink) throws InterruptedException {
        Ole32 ole=Ole32.INSTANCE;
        check(ole.CoInitializeEx(null,0).intValue(),"COM initialization");
        try {
            PointerByReference out=new PointerByReference();
            check(ole.CoCreateInstance(new CLSID("{BCDE0395-E52F-467C-8E3D-C4579291692E}"),
                    null,1,new IID(ENUMERATOR),out).intValue(),"Device enumeration");
            try (Com devices=new Com(out.getValue())) {
                // IMMDeviceEnumerator::GetDefaultAudioEndpoint(eRender, eMultimedia).
                check(devices.invoke(4,0,1,out),"Default playback device");
                try (Com device=new Com(out.getValue())) {
                    check(device.invoke(3,new IID(CLIENT),1,null,out),"Playback client");
                    try (Com client=new Com(out.getValue())) { capture(client,stop,sink); }
                }
            }
        } finally { ole.CoUninitialize(); }
    }

    private static void capture(Com client,BooleanSupplier stop,Sink sink) throws InterruptedException {
        // WAVEFORMATEX PCM. Let Windows convert the device mix to 48 kHz stereo.
        try (Memory fmt=new Memory(18)) {
            fmt.clear();
            fmt.setShort(0,(short)1);
            fmt.setShort(2,(short)2);
            fmt.setInt(4,48000);
            fmt.setInt(8,192000);
            fmt.setShort(12,(short)4);
            fmt.setShort(14,(short)16);
            check(client.invoke(3,0,LOOPBACK|AUTO_CONVERT,1_000_000L,0L,fmt,null),"Playback loopback");
        }
        PointerByReference out=new PointerByReference();
        check(client.invoke(14,new IID(CAPTURE),out),"Audio capture service");
        try (Com packets=new Com(out.getValue())) {
            check(client.invoke(10),"Start playback capture");
            try { drain(packets,stop,sink); }
            finally { check(client.invoke(11),"Stop playback capture"); }
        }
    }

    private static void drain(Com packets,BooleanSupplier stop,Sink sink) throws InterruptedException {
        PointerByReference data=new PointerByReference();
        IntByReference frames=new IntByReference(), flags=new IntByReference();
        byte[] stereo=new byte[48000*4], mono=new byte[48000*2];
        while (!stop.getAsBoolean()) {
            // IAudioCaptureClient::GetBuffer returns AUDCLNT_S_BUFFER_EMPTY when idle.
            int hr=packets.invoke(3,data,frames,flags,null,null);
            check(hr,"Read playback");
            if (hr==0x08890001 || frames.getValue()==0) { Thread.sleep(5); continue; }
            int n=frames.getValue();
            long time=System.nanoTime()-n*1_000_000_000L/48000;
            try {
                if (n<0 || n>mono.length/2) throw new IllegalStateException("Invalid playback packet");
                if ((flags.getValue() & SILENT)!=0) java.util.Arrays.fill(mono,0,n*2,(byte)0);
                else {
                    data.getValue().read(0,stereo,0,n*4);
                    for(int i=0;i<n;i++) {
                        int j=4*i;
                        int left=(stereo[j]&255)|(stereo[j+1]<<8);
                        int right=(stereo[j+2]&255)|(stereo[j+3]<<8);
                        int mix=(left+right)/2;
                        mono[2*i]=(byte)mix;
                        mono[2*i+1]=(byte)(mix>>8);
                    }
                }
            } finally { check(packets.invoke(4,n),"Release playback packet"); }
            sink.write(mono,n*2,time);
        }
    }
}
