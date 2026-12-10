package com.yourname.radaraddon.dhground;

import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

/** One atomic S2C material/light chunk, on the independent dh_ground v13 channel (message 5). */
public final class DhGroundObjectPacket {
    public static final int MAX_PAYLOAD_BYTES = DhGroundObjectCodec.MAX_BYTES + 512;
    public final String dimension;
    public final long epoch, subscription;
    public final DhGroundObjectChunk chunk;

    public DhGroundObjectPacket(String dimension, long epoch, long subscription, DhGroundObjectChunk chunk) {
        if (dimension == null || dimension.length() > 128) throw new IllegalArgumentException("Observed chunk dimension");
        this.dimension = dimension; this.epoch = epoch; this.subscription = subscription; this.chunk = chunk;
    }

    public static void encode(DhGroundObjectPacket m, FriendlyByteBuf b) {
        if (m.chunk == null) throw new IllegalArgumentException("Cannot send incomplete observed chunk");
        b.writeByte(DhGroundNetwork.FORMAT); b.writeUtf(m.dimension, 128); b.writeLong(m.epoch); b.writeLong(m.subscription);
        b.writeByteArray(DhGroundObjectCodec.encode(m.chunk));
    }

    public static DhGroundObjectPacket decode(FriendlyByteBuf b) {
        if (!DhGroundNetwork.sameFormat(b.readUnsignedByte(), "observed objects")) {
            b.skipBytes(b.readableBytes()); return new DhGroundObjectPacket("", 0, 0, null);
        }
        String dimension = b.readUtf(128); long epoch = b.readLong(), subscription = b.readLong();
        DhGroundObjectChunk chunk = DhGroundObjectCodec.decode(b.readByteArray(DhGroundObjectCodec.MAX_BYTES));
        if (b.readableBytes() != 0) throw new IllegalArgumentException("Trailing observed chunk bytes");
        return new DhGroundObjectPacket(dimension, epoch, subscription, chunk);
    }

    public static void handle(DhGroundObjectPacket m, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        DhGroundObjectDelivery delivery = new DhGroundObjectDelivery(m, context.getNetworkManager());
        context.enqueueWork(() -> {
            if (m.chunk != null) com.yourname.radaraddon.network.SafeClientDispatch.run(DhGroundNetwork.CLIENT_HOOKS,
                    "objects", DhGroundObjectDelivery.class, delivery);
        });
        context.setPacketHandled(true);
    }
}
