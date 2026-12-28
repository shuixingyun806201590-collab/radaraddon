package com.yourname.radaraddon.dhground;

import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import java.util.Arrays;

/** Run unchanged against either pair of DhGroundObjectChunk / DhGroundObjectCodec sources. */
public final class DecodeCheck {
    private static volatile DhGroundObjectChunk result;

    private static void check(boolean ok, String issue) {
        if (!ok) throw new AssertionError(issue);
    }

    private static byte[] fixture(int count) {
        int[] offsets = new int[DhGroundObjectChunk.COLUMNS + 1], rgb = new int[count];
        short[] bottom = new short[count], top = new short[count], ids = new short[count];
        byte[] kinds = new byte[count], lights = new byte[count * DhGroundObjectChunk.FACE_COUNT];
        String[] palette = count == 0 ? new String[0]
                : new String[]{"minecraft:stone", "\u73bb\u7483\ud83c\udf33", "", "x".repeat(256)};
        byte[] tints = new byte[palette.length];
        for (int c = 0; c < offsets.length; c++) offsets[c] = c * count / DhGroundObjectChunk.COLUMNS;
        for (int i = 0; i < count; i++) {
            bottom[i] = (short) (-64 + i % 32 * 2);
            top[i] = (short) (bottom[i] + 1);
            ids[i] = (short) (i % palette.length);
            rgb[i] = 0xff0000 | i;
            kinds[i] = (byte) (1 + i % 5);
        }
        for (int i = 0; i < lights.length; i++) lights[i] = (byte) i;
        DhGroundObjectChunk chunk = new DhGroundObjectChunk(-351, 5, -64, 320, 42, offsets,
                bottom, top, rgb, kinds, palette, tints, ids, lights);
        DhGroundObjectChunk snapshot = DhGroundObjectChunk.snapshot(-351, 5, -64, 320, 42, offsets,
                count, bottom, top, rgb, kinds, palette.length, palette, tints, ids, lights);
        byte[] bytes = DhGroundObjectCodec.encode(chunk);
        Arrays.fill(offsets, -1); Arrays.fill(bottom, (short) 7); Arrays.fill(top, (short) 7);
        Arrays.fill(rgb, 0); Arrays.fill(kinds, (byte) 0); Arrays.fill(palette, "changed");
        Arrays.fill(tints, (byte) 4); Arrays.fill(ids, (short) 9); Arrays.fill(lights, (byte) 0);
        check(Arrays.equals(bytes, DhGroundObjectCodec.encode(chunk)), "public constructor retained inputs");
        check(Arrays.equals(bytes, DhGroundObjectCodec.encode(snapshot)), "snapshot retained scratch");
        byte[] input = bytes.clone();
        DhGroundObjectChunk decoded = DhGroundObjectCodec.decode(input);
        Arrays.fill(input, (byte) 0);
        check(decoded.revision == 42 && chunk.sameContent(decoded), "decoded contents or ownership");
        check(Arrays.equals(bytes, DhGroundObjectCodec.encode(decoded)), "wire round trip");
        return bytes;
    }

    private static void reject(byte[] body) {
        try {
            DhGroundObjectCodec.decode(body);
        } catch (IllegalArgumentException expected) {
            return;
        }
        throw new AssertionError("accepted malformed body");
    }

    private static void corrupt(byte[] body, int at, int value) {
        byte[] bad = body.clone();
        bad[at] = (byte) value;
        reject(bad);
    }

    private static void malformed(byte[] body) {
        int palette = DhGroundObjectCodec.HEADER_BYTES;
        int span = body.length - DhGroundObjectCodec.SPAN_BYTES;
        reject(Arrays.copyOf(body, body.length - 1));
        reject(Arrays.copyOf(body, body.length + 1));
        reject(new byte[DhGroundObjectCodec.MAX_BYTES + 1]);
        // An empty chunk claiming four names, with only the first name present.
        byte[] truncated = Arrays.copyOf(body, palette + 18);
        truncated[26] = truncated[palette - 1] = 0;
        reject(truncated);
        corrupt(body, 4, 0);               // version
        corrupt(body, 25, 0xff);          // span count
        corrupt(body, 29, 65);            // column overflow
        corrupt(body, palette, 8);        // invalid tint
        corrupt(body, palette + 1, 2);    // name too large
        corrupt(body, palette + 3, 0xff); // invalid UTF-8
        corrupt(body, palette + 17, 0xc2); // incomplete UTF-8 at name boundary
        corrupt(body, palette + 3, 0);    // control character
        corrupt(body, span + 7, 0);       // kind
        corrupt(body, span + 8, 0xff);    // material ID
    }

    private static void measure(byte[] bytes, int runs) {
        if (!(ManagementFactory.getThreadMXBean() instanceof ThreadMXBean bean)
                || !bean.isThreadAllocatedMemorySupported() || !bean.isThreadAllocatedMemoryEnabled()) {
            System.out.println("Thread allocation measurement unavailable");
            return;
        }
        for (int i = 0; i < runs / 2; i++) result = DhGroundObjectCodec.decode(bytes);
        long start = bean.getCurrentThreadAllocatedBytes();
        for (int i = 0; i < runs; i++) result = DhGroundObjectCodec.decode(bytes);
        long allocated = bean.getCurrentThreadAllocatedBytes() - start;
        System.out.printf("spans=%d runs=%d bytesPerDecode=%d%n", result.size(), runs, allocated / runs);
    }

    public static void main(String[] args) {
        fixture(0);
        malformed(fixture(1));
        byte[] sample = fixture(1024), max = fixture(DhGroundObjectChunk.MAX_SPANS);
        System.out.println("DecodeCheck passed");
        measure(sample, 1024);
        measure(max, 128);
    }
}
