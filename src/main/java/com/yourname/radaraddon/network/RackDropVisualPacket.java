package com.yourname.radaraddon.network;

import com.yourname.radaraddon.BombDropSafe;
import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.NetworkEvent;
import java.util.UUID;
import java.util.function.Supplier;

/** Sent at release so the native model and its later virtual representation share one visual origin. */
@Mod.EventBusSubscriber(modid="radaraddon")
public record RackDropVisualPacket(ResourceLocation dimension, UUID id, long ship, Vec3 mount, Vec3 relative) {
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void release(EntityJoinLevelEvent event) {
        var e = event.getEntity();
        if (!(event.getLevel() instanceof ServerLevel level) || event.loadedFromDisk() || e.tickCount != 0
                || !(e instanceof net.minecraft.world.entity.projectile.Projectile) || !BombDropSafe.isDropTagged(e)) return;
        var tag = e.getPersistentData();
        if (!tag.contains(BreadMissileVsSafety.NBT_RELEASE_LOCAL)) return;
        long shipId = BreadMissileVsSafety.launchShipId(e);
        var ship = VS2ReflectionHelper.getShipById(level, shipId);
        if (ship == null) return;
        Vec3 carrier = VS2ReflectionHelper.getPointWorldVelocity(ship, e.position()).scale(.05);
        if (carrier.lengthSqr() < 1) return;
        var point = tag.getCompound(BreadMissileVsSafety.NBT_RELEASE_LOCAL);
        var packet = new RackDropVisualPacket(level.dimension().location(), e.getUUID(), shipId,
                new Vec3(point.getDouble("x"), point.getDouble("y"), point.getDouble("z")),
                e.getDeltaMovement().subtract(carrier));
        for (var player : level.players()) {
            if (player.distanceToSqr(e) <= 256*256) ExtNetwork.sendToClient(player, packet);
        }
    }

    static void encode(RackDropVisualPacket p, FriendlyByteBuf b) {
        b.writeResourceLocation(p.dimension); b.writeUUID(p.id); b.writeLong(p.ship);
        b.writeDouble(p.mount.x); b.writeDouble(p.mount.y); b.writeDouble(p.mount.z);
        b.writeVector3f(p.relative.toVector3f());
    }
    static RackDropVisualPacket decode(FriendlyByteBuf b) {
        return new RackDropVisualPacket(b.readResourceLocation(), b.readUUID(), b.readLong(),
                new Vec3(b.readDouble(), b.readDouble(), b.readDouble()), new Vec3(b.readVector3f()));
    }
    static void handle(RackDropVisualPacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("com.yourname.radaraddon.client.RackDropVisual",
                "receive", RackDropVisualPacket.class, p));
        ctx.get().setPacketHandled(true);
    }
}
