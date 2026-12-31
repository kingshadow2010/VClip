package dev.vclip.encoder;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class TakeRunTest {
    @TempDir Path folder;

    @Test void preservesBytesAcrossBufferBoundariesAndSeveralRuns() throws IOException {
        Path path = folder.resolve("take.h264");
        var random = new Random(42);
        try (var runs = new Take.RawRuns(path)) {
            for (int run = 0; run < 3; run++) {
                var expected = new ByteArrayOutputStream();
                for (int size : new int[]{1, 65534, 2, 65536, 75001, 41}) {
                    byte[] frame = new byte[size];
                    random.nextBytes(frame);
                    expected.writeBytes(frame);
                    runs.append(frame);
                }
                runs.seal();
                assertArrayEquals(expected.toByteArray(), Files.readAllBytes(path));
                Files.delete(path);
            }
        }
    }

    @Test void neverAppendsToAnUnconsumedRun() throws IOException {
        Path path = folder.resolve("take.h264");
        try (var runs = new Take.RawRuns(path)) {
            assertThrows(IOException.class, runs::seal);
            assertFalse(Files.exists(path));
            runs.append(new byte[]{4, 8});
            runs.seal();
            assertThrows(FileAlreadyExistsException.class, () -> runs.append(new byte[]{9}));
            assertArrayEquals(new byte[]{4, 8}, Files.readAllBytes(path));
        }
    }

    @Test void failedRecordingReleasesTheFileForCleanup() throws IOException {
        Path path = folder.resolve("take.h264");
        IOException stop = new IOException("cancelled");
        IOException thrown = assertThrows(IOException.class, () -> {
            try (var runs = new Take.RawRuns(path)) {
                runs.append(new byte[1024]);
                throw stop;
            }
        });
        assertSame(stop, thrown);
        Files.delete(path);
        assertFalse(Files.exists(path));
    }
}
