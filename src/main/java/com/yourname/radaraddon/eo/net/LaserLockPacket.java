package com.yourname.radaraddon.eo.net;

import com.yourname.radaraddon.network.SafeClientDispatch;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

/** Read-only, addressed to the operator. Has no control or launch authority. */
public record LaserLockPacket(ResourceLocation dimension, long tick, int code, boolean active,
                              int locks, Vec3 spot, String reason) {
    static void encode(LaserLockPacket p, FriendlyByteBuf b) {
        b.writeResourceLocation(p.dimension);
        b.writeLong(p.tick);
        b.writeVarInt(p.code);
        b.writeBoolean(p.active);
        b.writeVarInt(p.locks);
        b.writeBoolean(p.spot != null);
        if (p.spot != null) {
            b.writeDouble(p.spot.x);
            b.writeDouble(p.spot.y);
            b.writeDouble(p.spot.z);
        }
        b.writeUtf(p.reason, 12);
    }
    static LaserLockPacket decode(FriendlyByteBuf b) {
        ResourceLocation dim = b.readResourceLocation();
        long tick = b.readLong();
        int code = b.readVarInt();
        boolean active = b.readBoolean();
        int locks = b.readVarInt();
        Vec3 spot = b.readBoolean() ? new Vec3(b.readDouble(), b.readDouble(), b.readDouble()) : null;
        if (code < 1 || code > 9999 || locks < 0 || locks > 512 || spot != null && !Double.isFinite(spot.lengthSqr()))
            throw new IllegalArgumentException("Invalid laser status");
        return new LaserLockPacket(dim, tick, code, active, locks, spot, b.readUtf(12));
    }
    static void handle(LaserLockPacket packet, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("com.yourname.radaraddon.client.LaserLockClient",
                "receive", LaserLockPacket.class, packet));
        ctx.get().setPacketHandled(true);
    }
}
