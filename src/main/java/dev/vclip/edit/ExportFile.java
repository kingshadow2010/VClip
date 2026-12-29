package dev.vclip.edit;

import java.io.IOException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

/** Own the temporary MP4 until publication. Only used on the export worker.
 * Closing in reverse order keeps an encoder error primary even if the OS
 * still refuses deletion. Never scan a folder for other jobs' partial files. */
final class ExportFile implements AutoCloseable {
    final Path path;

    ExportFile(Path folder) throws IOException {
        path = Files.createTempFile(folder, ".movie-", ".part");
    }

    static final class StopFailure extends IOException {
        StopFailure() { super("FFmpeg did not stop. Retry after the encoder exits."); }
    }

    record Writer(Process process) implements AutoCloseable {
        @Override public void close() throws StopFailure {
            if (!process.isAlive()) return;
            process.toHandle().destroyForcibly();
            long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            boolean interrupted = false;
            try {
                while (process.isAlive()) {
                    long left = end - System.nanoTime();
                    if (left <= 0) throw new StopFailure();
                    try {
                        process.waitFor(left, TimeUnit.NANOSECONDS);
                    } catch (InterruptedException cancelled) {
                        interrupted = true;
                    }
                }
            } finally {
                if (interrupted) Thread.currentThread().interrupt();
            }
        }
    }

    @FunctionalInterface interface Delete { void run() throws IOException; }

    // Windows can hold the file handle briefly even after process termination.
    static void retryDelete(Delete delete) throws IOException {
        boolean interrupted = false;
        try {
            for (int attempt = 0; ; attempt++) {
                try {
                    delete.run();
                    return;
                } catch (FileSystemException locked) {
                    if (attempt == 6) throw locked;
                    try {
                        Thread.sleep(50L << attempt);
                    } catch (InterruptedException cancelled) {
                        interrupted = true;
                    }
                }
            }
        } finally {
            if (interrupted) Thread.currentThread().interrupt();
        }
    }

    @Override public void close() throws IOException {
        try {
            retryDelete(() -> Files.deleteIfExists(path));
        } catch (IOException error) {
            // Cancelled jobs report cancellation, so also log a persistent lock.
            System.getLogger("VClip").log(System.Logger.Level.WARNING,
                    "Unable to remove incomplete export " + path, error);
            throw error;
        }
    }
}
