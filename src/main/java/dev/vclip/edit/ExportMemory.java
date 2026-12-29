package dev.vclip.edit;

import com.sun.jna.platform.win32.Kernel32;
import com.sun.jna.platform.win32.WinBase.MEMORYSTATUSEX;
import java.io.IOException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.LongSupplier;

/** Sample the Windows commit budget on the export worker, never on the game thread.
 * Low physical free RAM alone is normal on a machine using the filesystem cache. */
final class ExportMemory {
    static final long MIB = 1L << 20;
    private static final long RESERVE = 512 * MIB;
    private static final AtomicBoolean unavailable = new AtomicBoolean();

    private final LongSupplier available;
    ExportMemory() { this(ExportMemory::windowsCommit); }
    ExportMemory(LongSupplier available) { this.available = available; }

    static final class Pressure extends IOException {
        Pressure(long bytes) {
            super("Low system memory (" + bytes / MIB + " MiB commit available). Free memory and retry the export.");
        }
    }

    private static long windowsCommit() {
        if (!System.getProperty("os.name", "").startsWith("Windows") || unavailable.get()) return Long.MAX_VALUE;
        try {
            var info = new MEMORYSTATUSEX();
            if (!Kernel32.INSTANCE.GlobalMemoryStatusEx(info))
                throw new IllegalStateException("GlobalMemoryStatusEx failed: " + Kernel32.INSTANCE.GetLastError());
            return info.ullAvailPageFile.longValue();
        } catch (RuntimeException | LinkageError error) {
            if (unavailable.compareAndSet(false, true))
                System.getLogger("VClip").log(System.Logger.Level.WARNING, "Export memory checks unavailable", error);
            return Long.MAX_VALUE;
        }
    }

    void before(MovieExport.Profile profile) throws Pressure {
        // Leave room for the client and live recording, plus working surfaces and encoder lookahead.
        long scratch = 192 * MIB + 96L * profile.width() * profile.height();
        long free = available.getAsLong();
        if (free < RESERVE + scratch) throw new Pressure(free);
    }

    void during() throws Pressure {
        long free = available.getAsLong();
        if (free < RESERVE) throw new Pressure(free);
    }
}
