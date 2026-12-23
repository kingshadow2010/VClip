package dev.vclip.encoder;

import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.HexFormat;

/** Called only by the replay and library workers. Publish verified files in one rename. */
final class BundledTools {
    private static final String ROOT = "/dev/vclip/native/win64/";
    private static Tools ready;

    static boolean available() {
        String arch = System.getProperty("os.arch");
        return ("amd64".equalsIgnoreCase(arch) || "x86_64".equalsIgnoreCase(arch))
            && BundledTools.class.getResource(ROOT+"ffmpeg.exe") != null;
    }

    static synchronized Tools install() throws IOException {
        if (ready != null && Files.isExecutable(Path.of(ready.ffmpeg()))
                && Files.isExecutable(Path.of(ready.ffprobe()))) return ready;
        var hashes = new java.util.HashMap<String,String>();
        try (InputStream input = BundledTools.class.getResourceAsStream(ROOT+"checksums.sha256")) {
            if (input == null) throw new IOException("Missing VClip runtime checksums. Reinstall the Windows JAR.");
            for (String line : new String(input.readAllBytes(), java.nio.charset.StandardCharsets.US_ASCII).lines().toList()) {
                String[] parts = line.split(" +", 2);
                if (parts.length != 2 || !parts[0].matches("[0-9a-f]{64}"))
                    throw new IOException("Invalid VClip runtime checksums");
                hashes.put(parts[1], parts[0]);
            }
        }
        String ff = hashes.get("ffmpeg.exe"), probe = hashes.get("ffprobe.exe");
        if (ff == null || probe == null) throw new IOException("Incomplete VClip runtime checksums");
        Path dir = Path.of(System.getProperty("user.home"), ".vclip", "runtime",
                "win64-" + ff.substring(0,12) + "-" + probe.substring(0,12));
        try {
            Files.createDirectories(dir);
            for (String name : new String[]{"COPYING.GPLv3", "NOTICE.txt", "ffmpeg.exe", "ffprobe.exe"}) {
                String hash = hashes.get(name);
                if (hash == null) throw new IOException("Missing checksum for " + name);
                ensure(dir.resolve(name), hash);
            }
            return ready = new Tools(dir.resolve("ffmpeg.exe").toString(), dir.resolve("ffprobe.exe").toString());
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
