import com.yourname.radaraddon.vsr.ShipChunkPacketCheck;

import java.nio.ByteBuffer;
import java.util.Arrays;

/** Synthetic 1.20.1 section streams. Run with tools/ai/shipchunk102/check.py. */
public final class ShipChunkPacketChecks {
    private static int checks;
    private static void check(boolean ok, String why) {
        checks++;
        if (!ok) throw new AssertionError(why);
    }

    private static void varInt(ByteBuffer out, int n) {
        while (n >= 128) {
            out.put((byte)(n | 128));
            n >>>= 7;
        }
        out.put((byte)n);
    }

    private static void section(ByteBuffer out, int count, int state, int bits, int biome) {
        out.putShort((short)count).put((byte)0);
        varInt(out, state);
        out.put((byte)0).put((byte)bits);
        if (bits == 0) {
            varInt(out, biome);
            out.put((byte)0);
            return;
        }
        if (bits <= 3) out.put((byte)2).put((byte)0).put((byte)1);
        int step = 64 / bits;
        varInt(out, (64 + step - 1) / step);
        for (int i = 0; i < 64; i += step) out.putLong(biome);
    }

    private static byte[] payload(int n, int changing, int bits, int biome, int wide, boolean padded) {
        ByteBuffer out = ByteBuffer.allocate(1024);
        for (int i = 0; i < n; i++) {
            if (i < changing) section(out, 0, 0, bits, biome);
            else section(out, 0, 0, 0, i < changing + wide ? 200 : 0);
        }
        return Arrays.copyOf(out.array(), out.position() + (padded ? n : 0));
    }

    private static boolean valid(ByteBuffer in, int n) {
        return ShipChunkPacketCheck.complete(in, n, id -> id < 1024 ? Integer.valueOf(id) : null,
                id -> id == 0, 300, id -> id < 300 && id != 47 ? Boolean.TRUE : null);
    }

    private static boolean valid(byte[] bytes) {
        return valid(ByteBuffer.wrap(bytes), 24);
    }

    private static void corrupt(byte[] source, int at, int value) {
        byte[] bad = source.clone();
        bad[at] = (byte)value;
        check(!valid(bad), "bad byte " + at + "=" + value);
    }

    public static void main(String[] args) {
        check(!ShipChunkPacketCheck.far(99999, -99999), "local bypass");
        check(ShipChunkPacketCheck.far(-100000, 0) && ShipChunkPacketCheck.far(0, 100000), "far boundary");
        byte[] compact = payload(24, 0, 0, 0, 0, false);
        byte[] padded = payload(24, 0, 0, 0, 0, true);
        byte[] mixed = payload(24, 8, 1, 1, 8, true);
        byte[] shortWorld = payload(16, 0, 0, 0, 0, true);
        check(compact.length == 192 && valid(compact), "compact clearing update");
        check(padded.length == 216 && valid(padded), "vanilla clearing update");
        check(mixed.length == 304 && valid(mixed), "304 complete, mixed biomes");
        check(shortWorld.length == 144 && valid(ByteBuffer.wrap(shortWorld), 16), "144 complete, short dimension");
        check(!valid(shortWorld), "144 incomplete, normal dimension");
        check(!valid(Arrays.copyOf(payload(24, 13, 1, 1, 0, false), 304)), "304 incomplete");
        check(!valid(new byte[304]) && !valid(new byte[400]), "unrelated trailing bytes");
        check(!valid(ByteBuffer.wrap(compact), 0) && !valid(ByteBuffer.wrap(compact), Integer.MAX_VALUE), "height bounds");
        for (int bits : new int[]{1, 2, 3, 9}) {
            byte[] complete = payload(24, 1, bits, bits == 9 ? 299 : 1, 0, false);
            check(valid(complete), "biome width " + bits);
            for (int i = 0; i < complete.length; i++)
                check(!valid(Arrays.copyOf(complete, i)), "truncated at " + i + ", biome bits " + bits);
        }
        check(!valid(payload(24, 1, 2, 2, 0, false)), "local palette index");
        check(!valid(payload(24, 1, 9, 300, 0, false)), "global biome out of range");
        check(!valid(payload(24, 1, 9, 47, 0, false)), "global biome missing");
        check(!valid(payload(24, 1, 8, 1, 0, false)), "wrong registry width");
        corrupt(compact, 1, 1); // air with nonempty count
        corrupt(compact, 2, 4); // block data cannot fit
        corrupt(compact, 3, 1); // non-air with empty count
        corrupt(compact, 4, 1); // unexpected packed block word
        corrupt(compact, 5, 255); // invalid biome width
        corrupt(compact, 6, 47); // missing biome
        corrupt(compact, 7, 1); // unexpected packed biome word
        corrupt(compact, compact.length - 1, 128); // unterminated VarInt
        corrupt(mixed, 6, 3); // three entries in a 1-bit palette
        corrupt(mixed, 9, 2); // impossible word count
        corrupt(padded, padded.length - 1, 7);
        byte[] overflow = compact.clone();
        Arrays.fill(overflow, 3, 8, (byte)255);
        check(!valid(overflow), "overflowing VarInt");
        for (int state : new int[]{891, 1400}) {
            ByteBuffer blocks = ByteBuffer.allocate(512);
            section(blocks, 4096, state, 0, 1);
            blocks.put(compact, 8, compact.length - 8);
            check(valid(blocks.flip(), 24) == (state == 891), "registered singleton block ID " + state);
        }
        ByteBuffer frame = ByteBuffer.allocateDirect(512);
        frame.position(13).put(mixed).flip().position(13);
        int end = frame.limit();
        check(valid(frame, 24) && valid(frame, 24), "both guards pass same bytes");
        check(frame.position() == 13 && frame.limit() == end, "reader indices unchanged");
        System.out.println("PASS " + checks + " short shipyard chunk checks");
    }
}
