package dev.vclip.edit;

import java.io.IOException;
import java.nio.file.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

class ExportFileTest {
    @TempDir Path root;

    @Test void cancellationStillRetriesTransientSharingViolation() throws Exception {
        var calls = new AtomicInteger();
        Thread.currentThread().interrupt();
        try {
            ExportFile.retryDelete(() -> {
                if (calls.incrementAndGet() <= 2) throw new FileSystemException("movie.part");
            });
            assertEquals(3, calls.get());
            assertTrue(Thread.currentThread().isInterrupted());
        } finally {
            Thread.interrupted();
        }
    }

    @Test void cleanupFailureCannotReplaceEncoderError() throws Exception {
        var encoder = new IOException("Encoder stalled");
        var file = new ExportFile(root);
        // Force a real, persistent deletion failure even on systems where
        // open files can be unlinked. Everything is isolated in @TempDir.
        Files.delete(file.path);
        Files.createDirectory(file.path);
        Path sentinel = Files.writeString(file.path.resolve("keep"), "safe");
        var error = assertThrows(IOException.class, () -> {
            try (file) { throw encoder; }
        });
        assertSame(encoder, error);
        assertEquals(1, error.getSuppressed().length);
        assertInstanceOf(FileSystemException.class, error.getSuppressed()[0]);
        assertEquals("safe", Files.readString(sentinel));
    }

    @Test void writerExitsBeforeDeletingOnlyItsOwnPartial() throws Exception {
        Path other = Files.writeString(root.resolve(".movie-other.part"), "keep");
        var file = new ExportFile(root);
        // Native Java launcher with a blocked stdin source, independent of FFmpeg.
        String java = System.getProperty("os.name").startsWith("Windows") ? "java.exe" : "java";
        Process child = new ProcessBuilder(Path.of(System.getProperty("java.home"),"bin",java).toString(),
                "-Xmx32m", "-XX:+UseSerialGC", "-cp", Path.of(Reader.class.getProtectionDomain()
                .getCodeSource().getLocation().toURI()).toString(), Reader.class.getName())
                .redirectErrorStream(true).redirectOutput(file.path.toFile()).start();
        try (file) {
            try (var guard = new ExportFile.Writer(child)) {
                assertTrue(child.isAlive());
            }
            assertFalse(child.isAlive());
        } finally {
            if (child.isAlive()) child.destroyForcibly();
        }
        assertFalse(Files.exists(file.path));
        assertEquals("keep", Files.readString(other));
    }

    public static final class Reader {
        public static void main(String[] args) throws IOException {
            System.in.read();
        }
    }
}
