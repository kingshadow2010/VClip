package dev.vclip.encoder;

import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.HexFormat;

/** Called only by the replay and library workers. Publish verified files in one rename. */
final class BundledTools {
    private static final String ROOT = "/dev/vclip/native/win64/";
    private static final String FFMPEG = "ed8f66cb877087a96f5bbb40a2944f0e764f2ad8870d5cb647360d912e62bc07";
    private static final String FFPROBE = "df0199f606faa88e9ad192732a7c3987acfb647663534c297772e17730611a08";
    private static Tools ready;

    static boolean available() {
        String arch = System.getProperty("os.arch");
        return ("amd64".equalsIgnoreCase(arch) || "x86_64".equalsIgnoreCase(arch))
            && BundledTools.class.getResource(ROOT+"ffmpeg.exe") != null;
    }

    static synchronized Tools install() throws IOException {
        Path dir = Path.of(System.getProperty("user.home"), ".vclip", "runtime", "gyan-9.1-win64");
        Path ff = dir.resolve("ffmpeg.exe"), probe = dir.resolve("ffprobe.exe");
        if (ready != null && Files.isExecutable(ff) && Files.isExecutable(probe)) return ready;
        try {
            Files.createDirectories(dir);
            ensure(ff, FFMPEG);
            ensure(probe, FFPROBE);
            return ready = new Tools(ff.toString(), probe.toString());
        } catch (IOException ex) {
            throw new IOException("Cannot prepare FFmpeg in " + dir + ". Check free space and permissions. " + ex.getMessage(), ex);
        }
    }

    private static void ensure(Path target, String hash) throws IOException {
        if (valid(target,hash)) return;
        Path tmp = Files.createTempFile(target.getParent(), "extract-", ".tmp");
        try (InputStream in = BundledTools.class.getResourceAsStream(ROOT+target.getFileName())) {
            if (in == null) throw new IOException("Missing bundled " + target.getFileName());
            Files.copy(in,tmp,StandardCopyOption.REPLACE_EXISTING);
            if (!valid(tmp,hash)) throw new IOException("Checksum mismatch for " + target.getFileName());
            try {
                Files.move(tmp,target,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException e) {
                // Another launcher may already have published and started the same build.
                if (!valid(target,hash)) throw e;
            }
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    private static boolean valid(Path path, String hash) throws IOException {
        if (!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)) return false;
        try (InputStream in = Files.newInputStream(path)) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            DigestInputStream stream = new DigestInputStream(in,digest);
            stream.transferTo(OutputStream.nullOutputStream());
            return hash.equals(HexFormat.of().formatHex(digest.digest()));
        } catch (NoSuchAlgorithmException e) {
            throw new AssertionError(e);
        }
    }
}
