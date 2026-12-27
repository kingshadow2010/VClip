package dev.vclip.edit;

import com.sun.jna.platform.win32.Kernel32;

/** Restrict priority changes to the worker we just started. Never reprioritize Minecraft. */
final class JobPriority {
    private JobPriority(){}
    static void background(Process process,boolean enabled){
        if(!enabled||!System.getProperty("os.name").startsWith("Windows"))return;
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
