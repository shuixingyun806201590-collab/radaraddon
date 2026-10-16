package com.yourname.radaraddon.munition.runtime.net;

import com.yourname.radaraddon.destruction.BackfaceFxPayload;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;
import java.nio.BufferUnderflowException;
import java.nio.ByteBuffer;
import java.util.function.Supplier;

/** Server to client: play one backface effect (OP-01). Wraps the pure payload record; layout lives there. */
public final class BackfaceFxPacket {
    final BackfaceFxPayload payload;
    public BackfaceFxPacket(BackfaceFxPayload payload) { this.payload = payload; }
    public BackfaceFxPayload payload() { return payload; }

    public static void encode(BackfaceFxPacket p, FriendlyByteBuf buf) {
        ByteBuffer out = ByteBuffer.allocate(p.payload.size());
        p.payload.write(out);
        buf.writeBytes(out.array(), 0, out.position());
    }

    public static BackfaceFxPacket decode(FriendlyByteBuf buf) {
        ByteBuffer in = buf.nioBuffer(buf.readerIndex(), buf.readableBytes());
        try {
            BackfaceFxPayload payload = BackfaceFxPayload.read(in);
            buf.skipBytes(in.position());
            return new BackfaceFxPacket(payload);
        } catch (BufferUnderflowException | IllegalArgumentException e) {
            throw new DecoderException("bad backface effect packet", e);
        }
    }

    public static void handle(BackfaceFxPacket p, Supplier<NetworkEvent.Context> context) {
        NetworkEvent.Context ctx = context.get();
        if (p.payload.finite()) ctx.enqueueWork(() -> MunitionClientBridge.backface(p.payload));
        ctx.setPacketHandled(true);
    }
}
