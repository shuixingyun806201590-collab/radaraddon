package com.yourname.radaraddon.dhground;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;

/** The decoder must detach even from a bounded view of a pooled direct network buffer. */
public final class BufferCheck {
    public static void main(String[] args) {
        int[] offsets = new int[257];
        Arrays.fill(offsets, 1, offsets.length, 1);
        var chunk = new DhGroundObjectChunk(0, 1, -64, 320, 4, offsets, new short[]{1},
                new short[]{4}, new int[]{0x123456}, new byte[]{1},
                new String[]{"石"}, new byte[]{1}, new short[]{0}, new byte[6]);
        byte[] bytes = DhGroundObjectCodec.encode(chunk);
        var source = ByteBuffer.allocateDirect(bytes.length + 11);
        for (int len = 0; len <= bytes.length + 1; len++) {
            source.clear().position(5).put(bytes);
            var view = source.asReadOnlyBuffer().order(ByteOrder.LITTLE_ENDIAN);
            view.position(5).limit(5 + len);
            try {
                var value = DhGroundObjectCodec.decodeBody(view);
                source.clear().put(new byte[source.capacity()]);
                if (len != bytes.length || view.hasRemaining() || !value.sameContent(chunk))
                    throw new AssertionError("bad size, ownership or cursor");
            } catch (IllegalArgumentException invalid) {
                if (len == bytes.length) throw invalid;
            }
        }
        System.out.println("PASS direct, offset, ownership, byte order, all truncations and trailing data");
    }
}
