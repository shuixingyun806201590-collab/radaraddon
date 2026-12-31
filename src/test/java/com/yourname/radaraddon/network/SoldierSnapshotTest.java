package com.yourname.radaraddon.network;

import com.yourname.radaraddon.campaign.soldier.SoldierKind;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import org.junit.Test;
import static org.junit.Assert.*;

public class SoldierSnapshotTest {
    private static final ResourceLocation WORLD = new ResourceLocation("test", "map");

    @Test public void roundTripKeepsKindAndEveryFlag() {
        assertEquals(512, SoldierSnapshot.LIMIT);
        var wire = new FriendlyByteBuf(Unpooled.buffer());
        try {
            for (int count : new int[]{0, 1, SoldierSnapshot.LIMIT}) {
                int[] ids = new int[count];
                long[] samples = new long[count];
                byte[] kinds = new byte[count];
                for (int i = 0; i < count; i++) {
                    ids[i] = i%2==0?30000+i:Integer.MIN_VALUE+i;
                    samples[i] = SoldierSnapshot.pack(-640.013 + i, 512 - i, 640.011 - i, 179f, i);
                    kinds[i] = (byte)(i % SoldierKind.COUNT);
                }
                SoldierSnapshot.encode(new SoldierSnapshot(WORLD, -2000, 320, 902, ids, samples, kinds), wire);
                if (count == 512) assertEquals(23+256*(12+14), wire.readableBytes());
                var result = SoldierSnapshot.decode(wire);
                assertEquals(WORLD, result.world());
                assertEquals(-2000, result.x());
                assertEquals(320, result.y());
                assertEquals(902, result.z());
                assertArrayEquals(ids, result.ids());
                assertArrayEquals(samples, result.samples());
                assertArrayEquals(kinds, result.kinds());
                assertFalse(wire.isReadable());
            }
        } finally {
            wire.release();
        }
    }

    @Test public void rejectsMismatchedOrOversizedArrays() {
        assertThrows(IllegalArgumentException.class, () ->
                new SoldierSnapshot(WORLD, 0, 0, 0, new int[1], new long[1], new byte[0]));
        assertThrows(IllegalArgumentException.class, () ->
                new SoldierSnapshot(WORLD, 0, 0, 0, new int[1], new long[0], new byte[1]));
        assertThrows(IllegalArgumentException.class, () ->
                new SoldierSnapshot(WORLD, 0, 0, 0, new int[513], new long[513], new byte[513]));
    }

    private static FriendlyByteBuf header(FriendlyByteBuf b, int n) {
        b.clear();
        b.writeResourceLocation(WORLD);
        b.writeZero(12);
        return b.writeVarInt(n);
    }

    @Test public void rejectsTruncationExcessDataAndInvalidKinds() {
        var wire = new FriendlyByteBuf(Unpooled.buffer());
        try {
            for (int n : new int[]{-1, 513}) {
                header(wire, n).writeZero(Math.max(0, n * 10));
                assertThrows(DecoderException.class, () -> SoldierSnapshot.decode(wire));
            }
            for (int id : new int[]{1, Integer.MAX_VALUE, Integer.MIN_VALUE}) {
                header(wire, 1).writeVarInt(id).writeLong(0).writeByte(0);
                assertEquals(id, SoldierSnapshot.decode(wire).ids()[0]);
                header(wire, 1).writeVarInt(id).writeLong(0);
                assertThrows(DecoderException.class, () -> SoldierSnapshot.decode(wire));
                header(wire, 1).writeVarInt(id).writeLong(0).writeByte(0).writeByte(1);
                assertThrows(DecoderException.class, () -> SoldierSnapshot.decode(wire));
            }
            for (int kind : new int[]{SoldierKind.COUNT, 255}) {
                header(wire, 1).writeVarInt(1).writeLong(0).writeByte(kind);
                assertThrows(DecoderException.class, () -> SoldierSnapshot.decode(wire));
            }
        } finally {
            wire.release();
        }
    }
}
