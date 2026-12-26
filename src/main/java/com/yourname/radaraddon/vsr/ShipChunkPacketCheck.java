package com.yourname.radaraddon.vsr;

import java.nio.ByteBuffer;
import java.util.function.IntFunction;
import java.util.function.Predicate;

/** Structural check for short 1.20.1 chunk payloads. No world or buffer mutation. */
public final class ShipChunkPacketCheck {
    public static final int SHORT_LIMIT = 400;

    private ShipChunkPacketCheck() {}

    public static boolean far(int x, int z) {
        return x <= -100_000 || x >= 100_000 || z <= -100_000 || z >= 100_000;
    }

    public static <S> boolean complete(ByteBuffer data, int sections, IntFunction<S> states, Predicate<S> air,
                                       int biomeCount, IntFunction<?> biomes) {
        if (data == null || data.remaining() >= SHORT_LIMIT || sections < 1
                || sections > data.remaining() / 8 || biomeCount < 1) return false;
        ByteBuffer in = data.duplicate(); // big endian, independent position
        for (int section = 0; section < sections; section++) {
            if (in.remaining() < 8) return false;
            int nonEmpty = in.getShort();
            // Any non-singleton block palette needs at least 2048 bytes of packed data.
            if (in.get() != 0) return false;
            int stateId = varInt(in);
            if (stateId < 0 || varInt(in) != 0) return false;
            S state = states.apply(stateId);
            if (state == null) return false;
            // Recounting a section also counts its non-empty fluids.
            if (air.test(state) ? nonEmpty != 0 : nonEmpty != 4096 && nonEmpty != 8192) return false;
            if (!biomeSection(in, biomeCount, biomes)) return false;
        }
        // Vanilla sizes the array length VarInt from 4096 logical blocks (2 bytes)
        // but writes the zero-length backing array (1 byte). Compact writers omit padding.
        if (in.remaining() != 0 && in.remaining() != sections) return false;
        while (in.hasRemaining()) if (in.get() != 0) return false;
        return true;
    }

    private static boolean biomeSection(ByteBuffer in, int biomeCount, IntFunction<?> biomes) {
        if (!in.hasRemaining()) return false;
        int bits = in.get() & 255;
        if (bits == 0) {
            int id = varInt(in);
            return id >= 0 && biomes.apply(id) != null && varInt(in) == 0;
        }
        boolean local = bits <= 3;
        int entries;
        if (local) {
            entries = varInt(in);
            if (entries <= 0 || entries > (1 << bits)) return false;
            for (int i = 0; i < entries; i++) {
                int id = varInt(in);
                if (id < 0 || biomes.apply(id) == null) return false;
            }
        } else {
            if (bits != 32 - Integer.numberOfLeadingZeros(biomeCount - 1)) return false;
            entries = biomeCount;
        }
        // SimpleBitStorage packs whole entries into each long, never across words.
        int perWord = 64 / bits, words = (64 + perWord - 1) / perWord;
        if (varInt(in) != words || in.remaining() < words * Long.BYTES) return false;
        long mask = (1L << bits) - 1;
        for (int base = 0; base < 64; base += perWord) {
            long word = in.getLong();
            for (int i = 0; i < perWord && base + i < 64; i++, word >>>= bits) {
                int value = (int)(word & mask);
                if (value >= entries || (!local && biomes.apply(value) == null)) return false;
            }
        }
        return true;
    }

    /** Non-negative IDs and lengths only. A truncated or overflowing VarInt is invalid. */
    private static int varInt(ByteBuffer in) {
        int value = 0;
        for (int shift = 0; shift <= 28 && in.hasRemaining(); shift += 7) {
            int b = in.get() & 255;
            if (shift == 28 && b > 7) return -1;
            value |= (b & 127) << shift;
            if (b < 128) return value;
        }
        return -1;
    }
}
