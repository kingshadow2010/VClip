package dev.vclip.encoder;
import java.io.*;
import java.util.Arrays;
import java.util.function.BiConsumer;

/** Split Annex B at FFmpeg's access unit delimiters. No codec implementation. */
public final class AccessUnits {
    private final BiConsumer<byte[], Boolean> sink;
    private byte[] data = new byte[65536];
    private int size, zeros, prefix;
    private boolean nal, idr, picture, sps, pps;

    public AccessUnits(BiConsumer<byte[], Boolean> sink) { this.sink = sink; }

    public void read(InputStream stream) throws IOException {
        byte[] block = new byte[65536];
        int n;
        while ((n = stream.read(block)) != -1) {
            for (int i = 0; i < n; i++) {
                byte b = block[i];
                if (nal) {
                    int type = b & 31;
                    if (type == 9 && picture) {
                        emit(prefix);
                        System.arraycopy(data, prefix, data, 0, size - prefix);
                        size -= prefix;
                        sps = pps = picture = idr = false;
                    }
                    if (type == 7) sps = true;
                    if (type == 8) pps = true;
                    if (type == 5) idr = true;
                    if (type == 5 || type == 1) picture = true;
                    nal = false;
                }
                if (b == 1 && zeros >= 2) {
                    prefix = size - Math.min(3, zeros);
                    nal = true;
                }
                zeros = b == 0 ? zeros + 1 : 0;
                if (size >= 8 * 1024 * 1024) throw new IOException("Missing H.264 delimiters or oversized frame");
                if (size == data.length) data = Arrays.copyOf(data, size * 2);
                data[size++] = b;
            }
        }
        if (picture) emit(size);
    }
    private void emit(int end) { sink.accept(Arrays.copyOf(data, end), idr && sps && pps); }
}
