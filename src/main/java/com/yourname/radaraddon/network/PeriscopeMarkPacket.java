package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.CoordinateDesignatorBlockEntity;
import com.yourname.radaraddon.block.entity.PeriscopeBlockEntity;
import com.yourname.radaraddon.block.entity.SonarBlockEntity;
import com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 潜望镜标定：写入同舰最近坐标指示器 + 声呐光学接触 + 火控粗锁。
 */
public class PeriscopeMarkPacket {

    private static final double SEARCH_RADIUS = 48.0;

    private final BlockPos periPos;
    private final double x, y, z;

    public PeriscopeMarkPacket(BlockPos periPos, double x, double y, double z) {
        this.periPos = periPos;
        this.x = x;
        this.y = y;
        this.z = z;
    }

    public static void encode(PeriscopeMarkPacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.periPos);
        buf.writeDouble(pkt.x);
        buf.writeDouble(pkt.y);
        buf.writeDouble(pkt.z);
    }

    public static PeriscopeMarkPacket decode(FriendlyByteBuf buf) {
        return new PeriscopeMarkPacket(buf.readBlockPos(), buf.readDouble(), buf.readDouble(), buf.readDouble());
    }

    public static void handle(PeriscopeMarkPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context c = ctx.get();
        c.enqueueWork(() -> {
            ServerPlayer player = c.getSender();
            if (player == null || !(player.level() instanceof ServerLevel level)) return;

            BlockEntity be = level.getBlockEntity(pkt.periPos);
            if (!(be instanceof PeriscopeBlockEntity peri)) return;
            if (peri.getUser() == null || !peri.getUser().equals(player.getUUID())) return;

            Object periShip = VS2ReflectionHelper.getShipManagingPos(level, pkt.periPos);
            long periShipId = periShip != null ? VS2ReflectionHelper.getShipId(periShip) : 0L;
            Vec3 hit = new Vec3(pkt.x, pkt.y, pkt.z);

            CoordinateDesignatorBlockEntity nearestDes = null;
            SonarBlockEntity nearestSonar = null;
            TrackingRadarBlockEntity nearestTrk = null;
            double bestDes = SEARCH_RADIUS * SEARCH_RADIUS;
            double bestSonar = SEARCH_RADIUS * SEARCH_RADIUS;
            double bestTrk = SEARCH_RADIUS * SEARCH_RADIUS;
            BlockPos center = pkt.periPos;
            int chunkR = (int) Math.ceil(SEARCH_RADIUS / 16.0) + 1;
            int cx0 = center.getX() >> 4;
            int cz0 = center.getZ() >> 4;

            for (int cx = cx0 - chunkR; cx <= cx0 + chunkR; cx++) {
                for (int cz = cz0 - chunkR; cz <= cz0 + chunkR; cz++) {
                    LevelChunk chunk = com.yourname.radaraddon.world.LoadedBlocks.chunk(level, cx, cz);
                    if (chunk == null) continue;
                    for (BlockEntity other : chunk.getBlockEntities().values()) {
                        BlockPos check = other.getBlockPos();
                        double distSq = center.distSqr(check);
                        if (distSq > SEARCH_RADIUS * SEARCH_RADIUS) continue;

                        Object otherShip = VS2ReflectionHelper.getShipManagingPos(level, check);
                        long otherShipId = otherShip != null ? VS2ReflectionHelper.getShipId(otherShip) : 0L;
                        if (periShipId != 0L) {
                            if (otherShipId != periShipId) continue;
                        } else if (otherShipId != 0L) {
                            continue;
                        }

                        if (other instanceof CoordinateDesignatorBlockEntity des && distSq < bestDes) {
                            bestDes = distSq;
                            nearestDes = des;
                        }
                        if (other instanceof SonarBlockEntity sonar && distSq < bestSonar) {
                            bestSonar = distSq;
                            nearestSonar = sonar;
                        }
                        if (TrackingRadarBlockEntity.of(other) instanceof TrackingRadarBlockEntity trk && distSq < bestTrk) {
                            bestTrk = distSq;
                            nearestTrk = trk;
                        }
                    }
                }
            }

            StringBuilder msg = new StringBuilder();
            if (nearestDes != null) {
                double heightOffset = hit.y - nearestDes.getBlockPos().getY();
                nearestDes.setManualTarget(hit, heightOffset);
                msg.append("§a指示器已标定");
            } else {
                msg.append("§e无坐标指示器");
            }
            if (nearestSonar != null) {
                nearestSonar.injectPeriscopeCue(hit);
                msg.append(" §b· 声呐已写入接触");
            } else {
                msg.append(" §7· 无声呐");
            }
            if (nearestTrk != null) {
                long coarseId = 0L;
                double bestD = 120.0 * 120.0;
                for (var r : VS2ReflectionHelper.scanShips(level, hit, 200)) {
                    if (r == null || r.center == null) continue;
                    if (periShipId != 0L && r.shipId == periShipId) continue;
                    double d = hit.distanceToSqr(r.center);
                    if (d < bestD) {
                        bestD = d;
                        coarseId = r.shipId;
                    }
                }
                if (coarseId != 0L) {
                    nearestTrk.addToQueue(coarseId);
                    if (nearestTrk.isLocked() && nearestTrk.getLockedShipId() != coarseId) {
                        nearestTrk.unlock();
                    }
                    if (!nearestTrk.isLocked()) {
                        nearestTrk.lock(coarseId);
                    }
                    msg.append(" §c· 火控粗锁 #").append(coarseId);
                } else {
                    msg.append(" §7· 无近距目标");
                }
            } else {
                msg.append(" §7· 无火控");
            }
            msg.append(String.format(" §f(%.0f, %.0f, %.0f)", hit.x, hit.y, hit.z));
            player.displayClientMessage(Component.literal(msg.toString()), true);
        });
        c.setPacketHandled(true);
    }
}
