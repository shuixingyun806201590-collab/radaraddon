package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.LaserTargetingPodBlockEntity;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 客户端 → 服务端：锁定指定 VS 舰（或准星锥内最近）/ 解锁 */
public class LaserPodLockPacket {
    public final BlockPos pos;
    public final boolean clear;
    public final double lookX, lookY, lookZ;
    /** 0 = 按朝向锥挑选（旧行为）；非 0 = 明确锁这艘 */
    public final long shipId;

    public LaserPodLockPacket(BlockPos pos, boolean clear, double lookX, double lookY, double lookZ) {
        this(pos, clear, lookX, lookY, lookZ, 0L);
    }

    public LaserPodLockPacket(BlockPos pos, boolean clear, double lookX, double lookY, double lookZ, long shipId) {
        this.pos = pos;
        this.clear = clear;
        this.lookX = lookX;
        this.lookY = lookY;
        this.lookZ = lookZ;
        this.shipId = shipId;
    }

    public static void encode(LaserPodLockPacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.pos);
        buf.writeBoolean(p.clear);
        buf.writeDouble(p.lookX);
        buf.writeDouble(p.lookY);
        buf.writeDouble(p.lookZ);
        buf.writeLong(p.shipId);
    }

    public static LaserPodLockPacket decode(FriendlyByteBuf buf) {
        return new LaserPodLockPacket(buf.readBlockPos(), buf.readBoolean(),
                buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readLong());
    }

    public static void handle(LaserPodLockPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context c = ctx.get();
        c.enqueueWork(() -> {
            ServerPlayer player = c.getSender();
            if (player == null || !(player.level() instanceof ServerLevel sl)) return;
            LaserTargetingPodBlockEntity pod = com.yourname.radaraddon.wingman.WingmanLaserBridge.require(player, pkt.pos);
            if (pod == null || pod.eo().hasSession() || pod instanceof com.yourname.radaraddon.eo.EoWingmanDevice) return;
            if (pkt.clear) {
                if (com.yourname.radaraddon.wingman.WingmanOps.isStationBlock(sl, pkt.pos)) {
                    com.yourname.radaraddon.wingman.WingmanOps.clearPointLock(sl, player, pkt.pos);
                    player.displayClientMessage(Component.literal("§7POINT 解锁"), true);
                    return;
                }
                LaserTargetingPodBlockEntity unlocked = com.yourname.radaraddon.wingman.WingmanLaserBridge.require(player, pkt.pos);
                if (unlocked == null) return;
                unlocked.setLockedShipId(0L);
                player.displayClientMessage(Component.literal("§7POINT 解锁"), true);
                return;
            }
            VsShipCache.update(sl);
            Vec3 look = new Vec3(pkt.lookX, pkt.lookY, pkt.lookZ);
            if (look.lengthSqr() < 1.0e-6 && pkt.shipId == 0L) return;
            if (look.lengthSqr() > 1.0e-6) look = look.normalize();
            Vec3 center = VsShipCache.getBlockWorldPos(sl, pkt.pos);
            Vec3 tip = LaserTargetingPodBlockEntity.tipWorld(sl, pod.getBlockState(), pkt.pos, center,
                    look.lengthSqr() > 1.0e-6 ? look : player.getLookAngle());

            long ownShip = 0L;
            Object own = VS2ReflectionHelper.getShipManagingPos(sl, pkt.pos);
            if (own != null) ownShip = VS2ReflectionHelper.getShipId(own);

            if (pkt.shipId != 0L) {
                if (pkt.shipId == ownShip) {
                    player.displayClientMessage(Component.literal("§c不能锁本舰"), true);
                    return;
                }
                Vec3 pos = null;
                Object ship = VS2ReflectionHelper.getShipById(sl, pkt.shipId);
                if (ship != null) pos = VS2ReflectionHelper.getShipPos(ship);
                if (pos == null) {
                    var cached = VsShipCache.get(sl, pkt.shipId);
                    if (cached.isPresent()) pos = cached.get().pos();
                }
                if (pos == null) {
                    player.displayClientMessage(Component.literal("§c目标已消失"), true);
                    return;
                }
                double dist = tip.distanceTo(pos);
                if (dist > LaserTargetingPodBlockEntity.MAX_LASE_RANGE) {
                    player.displayClientMessage(Component.literal("§c超出锁定距离"), true);
                    return;
                }
                pod.setLockedShipId(pkt.shipId);
                player.displayClientMessage(Component.literal("§aTRACK #" + pkt.shipId), true);
                com.yourname.radaraddon.airborne.AirborneCrewBus.onPodLockShip(sl, pkt.pos, pkt.shipId);
                return;
            }

            if (look.lengthSqr() < 1.0e-6) return;
            long best = 0L;
            double bestAng = Double.MAX_VALUE;
            double bestDist = Double.MAX_VALUE;
            for (VsShipCache.CachedShip ship : VsShipCache.query(sl, pkt.pos,
                    LaserTargetingPodBlockEntity.MAX_LASE_RANGE, Double.NEGATIVE_INFINITY)) {
                if (ship.id() == ownShip) continue;
                Vec3 to = ship.pos().subtract(tip);
                double dist = to.length();
                if (dist < 4 || dist > LaserTargetingPodBlockEntity.MAX_LASE_RANGE) continue;
                double cos = look.dot(to.scale(1.0 / dist));
                if (cos < 0.85) continue; // ~32° 锥
                double ang = 1.0 - cos;
                if (ang < bestAng - 1.0e-4 || (Math.abs(ang - bestAng) < 1.0e-4 && dist < bestDist)) {
                    bestAng = ang;
                    bestDist = dist;
                    best = ship.id();
                }
            }
            if (best != 0L) {
                pod.setLockedShipId(best);
                player.displayClientMessage(Component.literal("§aTRACK #" + best), true);
                com.yourname.radaraddon.airborne.AirborneCrewBus.onPodLockShip(sl, pkt.pos, best);
            } else {
                player.displayClientMessage(Component.literal("§c准星内无目标"), true);
            }
        });
        c.setPacketHandled(true);
    }
}
