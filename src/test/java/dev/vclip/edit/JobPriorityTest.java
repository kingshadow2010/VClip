package dev.vclip.edit;

import org.junit.jupiter.api.Test;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
import static org.junit.jupiter.api.Assertions.*;

class JobPriorityTest {
    @Test void workerPriorityAndCancellation() throws Exception {
        if (!System.getProperty("os.name").equals("Linux")) {
            // No platform may hide a missing tool behind a successful wrapper launch.
            assertThrows(java.io.IOException.class, () -> JobPriority.start(
                    new ProcessBuilder("vclip-missing-executable"), true));
            return;
        }
        int parent = niceness(ProcessHandle.current().pid());
        for (boolean background : new boolean[]{false, true}) {
            Process worker = JobPriority.start(new ProcessBuilder("/usr/bin/sleep", "10"), background);
            try {
                Path stat = Path.of("/proc", Long.toString(worker.pid()), "comm");
                for (int i = 0; i < 200 && !Files.readString(stat).trim().equals("sleep"); i++)
                    Thread.sleep(10);
                assertEquals("sleep", Files.readString(stat).trim());
                boolean adjusted = background && Files.isExecutable(Path.of("/usr/bin/nice"));
                assertEquals(adjusted ? Math.min(19, parent + 5) : parent, niceness(worker.pid()));
                assertEquals(parent, niceness(ProcessHandle.current().pid()));
            } finally {
                worker.destroyForcibly();
                assertTrue(worker.waitFor(5, TimeUnit.SECONDS));
            }
        }
    }

    private static int niceness(long pid) throws Exception {
        String stat = Files.readString(Path.of("/proc", Long.toString(pid), "stat"));
        // Field 19, with pid and the parenthesized command removed.
        return Integer.parseInt(stat.substring(stat.lastIndexOf(')') + 2).split(" ")[16]);
    }
}
