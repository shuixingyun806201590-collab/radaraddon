package com.yourname.radaraddon.client.observer.replay;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;

/** Stops gzip expansion before a malicious file can consume unbounded memory or CPU. */
final class ReplayLimitedInput extends FilterInputStream {
    private long remaining = ReplayLimits.MAX_DECODED_BYTES;
    ReplayLimitedInput(InputStream in) { super(in); }
    @Override public int read() throws IOException {
        if (remaining == 0) throw new IOException("录像解压上限");
        int value = in.read();
        if (value >= 0) remaining--;
        return value;
    }
    @Override public int read(byte[] b, int off, int len) throws IOException {
        if (len == 0) return 0;
        if (remaining == 0) throw new IOException("录像解压上限");
        int count = in.read(b, off, (int) Math.min(len, remaining));
        if (count > 0) remaining -= count;
        return count;
    }
}
