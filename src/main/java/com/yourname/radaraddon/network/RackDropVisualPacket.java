package com.yourname.radaraddon.network;

import com.yourname.radaraddon.bread.BombWhistleTier;
import com.yourname.radaraddon.bread.procedures.RackLaunchSpawn;
import net.minecraft.world.entity.Entity;
import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;
import java.util.UUID;
import java.util.function.Supplier;

/** Sent at release so the native model and its later virtual representation share one visual origin. */
public record RackDropVisualPacket(ResourceLocation dimension, UUID id, long ship, Vec3 mount, Vec3 relative,
                                   BombWhistleTier whistleTier) {
    public static void send(ServerLevel level, Entity e, RackLaunchSpawn launch, Vec3 relative) {
        long shipId = BreadMissileVsSafety.launchShipId(e);
        if (shipId == 0) return;
        Vec3 mount = launch == null ? null : launch.mount();
        var tag = e.getPersistentData();
        if (mount != null) {
            var point = new net.minecraft.nbt.CompoundTag();
            point.putDouble("x", mount.x); point.putDouble("y", mount.y); point.putDouble("z", mount.z);
            tag.put(BreadMissileVsSafety.NBT_RELEASE_LOCAL, point);
        } else if (tag.contains(BreadMissileVsSafety.NBT_RELEASE_LOCAL)) {
            var point = tag.getCompound(BreadMissileVsSafety.NBT_RELEASE_LOCAL);
            mount = new Vec3(point.getDouble("x"), point.getDouble("y"), point.getDouble("z"));
        } else {
            return;
        }
        var packet = new RackDropVisualPacket(level.dimension().location(), e.getUUID(), shipId, mount, relative,
                BombWhistleTier.of(e));
        for (var player : level.players()) {
            var seat = player.getVehicle();
            if (player.distanceToSqr(e) <= 256 * 256 || (seat != null && shipId == VS2ReflectionHelper.getShipId(
                    VS2ReflectionHelper.getShipManagingPos(level, seat.blockPosition())))) {
                ExtNetwork.sendToClient(player, packet);
            }
        }
    }

    static void encode(RackDropVisualPacket p, FriendlyByteBuf b) {
        b.writeResourceLocation(p.dimension); b.writeUUID(p.id); b.writeLong(p.ship);
        b.writeDouble(p.mount.x); b.writeDouble(p.mount.y); b.writeDouble(p.mount.z);
        b.writeVector3f(p.relative.toVector3f());
        b.writeByte(p.whistleTier == null ? 0 : p.whistleTier.wire);
    }
    static RackDropVisualPacket decode(FriendlyByteBuf b) {
        return new RackDropVisualPacket(b.readResourceLocation(), b.readUUID(), b.readLong(),
                new Vec3(b.readDouble(), b.readDouble(), b.readDouble()), new Vec3(b.readVector3f()),
                BombWhistleTier.fromWire(b.readUnsignedByte()));
    }
    static void handle(RackDropVisualPacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("com.yourname.radaraddon.client.RackDropVisual",
                "receive", RackDropVisualPacket.class, p));
        ctx.get().setPacketHandled(true);
    }
}
