package dev.vclip.edit;

import com.sun.jna.platform.win32.Kernel32;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Restrict priority changes to the worker we just started. Never reprioritize Minecraft. */
final class JobPriority {
    private JobPriority(){}
    private static final Path NICE = Path.of("/usr/bin/nice");

    static Process start(ProcessBuilder builder, boolean background) throws IOException {
        if (!background) return builder.start();
        String os = System.getProperty("os.name");
        if (os.equals("Linux") && Files.isExecutable(NICE)) {
            // Set niceness before FFmpeg starts its worker threads. nice execs in place,
            // so the process handle, pipes and cancellation still belong to FFmpeg.
            Path executable = Path.of(builder.command().getFirst());
            if (executable.isAbsolute() && Files.isExecutable(executable)) {
                var command = new ArrayList<>(List.of(NICE.toString(), "-n", "5", "--"));
                command.addAll(builder.command());
                builder.command(command);
            }
        }
        Process process = builder.start();
        if (os.startsWith("Windows")) lowerWindowsPriority(process);
        return process;
    }

    private static void lowerWindowsPriority(Process process) {
        try{
            var api=Kernel32.INSTANCE;
            var handle=api.OpenProcess(0x0200,false,(int)process.pid());
            if(handle==null)throw new IllegalStateException("OpenProcess: "+api.GetLastError());
            try{
                if(!api.SetPriorityClass(handle,new com.sun.jna.platform.win32.WinDef.DWORD(0x4000)))
                    throw new IllegalStateException("SetPriorityClass: "+api.GetLastError());
            }finally{api.CloseHandle(handle);}
        }catch(RuntimeException|LinkageError error){
            System.getLogger("VClip").log(System.Logger.Level.WARNING,"Keeping normal media worker priority",error);
        }
    }
}
