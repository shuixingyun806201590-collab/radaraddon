package com.yourname.radaraddon.dhground;

import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkEvent;

/** Client terrain coverage availability. Cannot request a wider server view or alter another player. */
public record DhGroundFlightPreferencePacket(ResourceLocation dimension, boolean covered) {
    public static void encode(DhGroundFlightPreferencePacket m, FriendlyByteBuf b) {
        b.writeByte(DhGroundNetwork.FORMAT); b.writeResourceLocation(m.dimension); b.writeBoolean(m.covered);
    }
    public static DhGroundFlightPreferencePacket decode(FriendlyByteBuf b) {
        if (!DhGroundNetwork.sameFormat(b.readUnsignedByte(), "flight terrain coverage")) {
            b.skipBytes(b.readableBytes());
            return new DhGroundFlightPreferencePacket(new ResourceLocation("radaraddon", "invalid"), false);
        }
        return new DhGroundFlightPreferencePacket(b.readResourceLocation(), b.readBoolean());
    }
    public static void handle(DhGroundFlightPreferencePacket m, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            var p = ctx.get().getSender();
            if (p != null && p.serverLevel().dimension().location().equals(m.dimension))
                com.yourname.radaraddon.world.FlightChunkRadius.meshCoverage(p, m.covered);
        });
        ctx.get().setPacketHandled(true);
    }
}
