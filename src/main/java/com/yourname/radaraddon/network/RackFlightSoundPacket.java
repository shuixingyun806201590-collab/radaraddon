package com.yourname.radaraddon.network;

import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

/** One instance of the original bread flight recording per successful rack release. */
public record RackFlightSoundPacket(int entityId, UUID id, Vec3 position, Vec3 velocity) {
    public static void play(ServerLevel level, Entity entity) {
        var packet = new RackFlightSoundPacket(entity.getId(), entity.getUUID(), entity.position(), entity.getDeltaMovement());
        for (var player : level.players()) {
            if (player.distanceToSqr(entity) <= 80 * 80) ExtNetwork.sendToClient(player, packet);
        }
    }

    static void encode(RackFlightSoundPacket p, FriendlyByteBuf b) {
        b.writeVarInt(p.entityId);
        b.writeUUID(p.id);
        b.writeDouble(p.position.x);
        b.writeDouble(p.position.y);
        b.writeDouble(p.position.z);
        b.writeVector3f(p.velocity.toVector3f());
    }

    static RackFlightSoundPacket decode(FriendlyByteBuf b) {
        return new RackFlightSoundPacket(b.readVarInt(), b.readUUID(), new Vec3(b.readDouble(), b.readDouble(), b.readDouble()), new Vec3(b.readVector3f()));
    }

    static void handle(RackFlightSoundPacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("com.yourname.radaraddon.client.RackFlightSound",
                "play", RackFlightSoundPacket.class, p));
        ctx.get().setPacketHandled(true);
    }
}
