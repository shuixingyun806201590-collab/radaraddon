package com.yourname.radaraddon.dhground;

import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

/** Leased opt-in only: the server chooses the actual world and position, never client supplied coordinates. */
public record DhGroundObjectDemandPacket(boolean enabled, int radius, long subscription) {
    public static void encode(DhGroundObjectDemandPacket m, FriendlyByteBuf b) {
        b.writeByte(DhGroundNetwork.FORMAT); b.writeBoolean(m.enabled); b.writeInt(m.radius); b.writeLong(m.subscription);
    }
    public static DhGroundObjectDemandPacket decode(FriendlyByteBuf b) {
        if (b.readableBytes() != 14 || !DhGroundNetwork.sameFormat(b.readUnsignedByte(), "object demand")) {
            b.skipBytes(b.readableBytes());
            return new DhGroundObjectDemandPacket(false, 0, -1);
        }
        return new DhGroundObjectDemandPacket(b.readBoolean(), b.readInt(), b.readLong());
    }
    public static void handle(DhGroundObjectDemandPacket m, Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        if (m.subscription >= 0 && m.radius >= 256 && m.radius <= 4096) context.enqueueWork(() -> {
            var player = context.getSender();
            if (player != null) DhGroundObjectServer.demand(player, m.enabled, m.radius, m.subscription);
        });
        context.setPacketHandled(true);
    }
}
