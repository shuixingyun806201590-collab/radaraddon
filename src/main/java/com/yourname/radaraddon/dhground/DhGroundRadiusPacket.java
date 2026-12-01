package com.yourname.radaraddon.dhground;

import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkEvent;

/** CHUNK-R1: terrain coverage only; not Minecraft's entity-tracking or cache radius. */
public record DhGroundRadiusPacket(ResourceLocation dimension, int radius) {
    public DhGroundRadiusPacket {
        if (radius < 2 || radius > 32) throw new IllegalArgumentException("terrain radius " + radius);
    }
    public static void encode(DhGroundRadiusPacket m, FriendlyByteBuf b) {
        b.writeByte(DhGroundNetwork.FORMAT); b.writeResourceLocation(m.dimension); b.writeByte(m.radius);
    }
    public static DhGroundRadiusPacket decode(FriendlyByteBuf b) {
        if (!DhGroundNetwork.sameFormat(b.readUnsignedByte(), "terrain radius")) {
            b.skipBytes(b.readableBytes());
            return new DhGroundRadiusPacket(new ResourceLocation("radaraddon", "invalid"), 32);
        }
        return new DhGroundRadiusPacket(b.readResourceLocation(), b.readUnsignedByte());
    }
    public static void handle(DhGroundRadiusPacket m, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> com.yourname.radaraddon.network.SafeClientDispatch.run(
                DhGroundNetwork.CLIENT_HOOKS, "radius", DhGroundRadiusPacket.class, m));
        ctx.get().setPacketHandled(true);
    }
}
