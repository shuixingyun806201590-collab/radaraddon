package com.yourname.radaraddon.dhground;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;

public final class PacketCheck {
    public static void main(String[] args) {
        var chunk = new DhGroundObjectChunk(-2, 1, -64, 320, 2, new int[257],
                new short[0], new short[0], new int[0], new byte[0]);
        var original = new DhGroundObjectPacket("minecraft:overworld", 8123, 774, chunk);
        var encoded = new FriendlyByteBuf(Unpooled.buffer());
        DhGroundObjectPacket.encode(original, encoded);
        byte[] wire = new byte[encoded.readableBytes()];
        encoded.readBytes(wire);
        encoded.release();
        for (int test = 0; test < 5; test++) {
            var source = switch (test) {
                case 0 -> Unpooled.wrappedBuffer(wire.clone());
                case 1 -> Unpooled.directBuffer().writeInt(0).writeBytes(wire).skipBytes(4);
                case 2 -> Unpooled.wrappedBuffer(Unpooled.wrappedBuffer(wire, 0, wire.length - 8),
                        Unpooled.wrappedBuffer(wire, wire.length - 8, 8));
                case 3 -> Unpooled.wrappedBuffer(wire, 0, wire.length - 1);
                default -> Unpooled.buffer().writeBytes(wire).writeByte(0);
            };
            var buf = new FriendlyByteBuf(source);
            try {
                // Channel construction needs a transformed Forge event bus. Exercise the current body offline.
                if (buf.readUnsignedByte() != DhGroundNetwork.FORMAT) throw new AssertionError("format");
                var decoded = DhGroundObjectPacket.decodeCurrent(buf);
                if (test >= 3 || buf.isReadable() || !original.dimension.equals(decoded.dimension)
                        || decoded.epoch != original.epoch || decoded.subscription != original.subscription
                        || !chunk.sameContent(decoded.chunk)) throw new AssertionError("packet " + test);
            } catch (IllegalArgumentException invalid) {
                if (test < 3) throw invalid;
            } finally {
                if (!buf.release()) throw new AssertionError("retained network buffer");
            }
        }
        System.out.println("PASS heap/direct/composite FriendlyByteBuf, length, ownership, epoch and subscription");
    }
}
