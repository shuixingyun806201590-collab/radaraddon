package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class HeadTrackLockPacket {
    public HeadTrackLockPacket() {}
    public static void encode(HeadTrackLockPacket pkt, FriendlyByteBuf buf) {}
    public static HeadTrackLockPacket decode(FriendlyByteBuf buf) { return new HeadTrackLockPacket(); }

    public static void handle(HeadTrackLockPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer player = ctx.get().getSender();
            if (player == null) return;

            BlockPos radarPos = AirborneRadarBlockEntity.HEADTRACK_PLAYERS.get(player.getUUID());
            if (radarPos == null) return;

            var level = player.level();
            if (!(level instanceof ServerLevel sl)) return;

            BlockEntity be = sl.getBlockEntity(radarPos);
            if (!(be instanceof AirborneRadarBlockEntity radar)) return;
            if (!radar.isPowered()) return;

            Vec3 eye = player.getEyePosition(1.0f);
            Vec3 look = player.getLookAngle();

            long bestShip = 0;
            double bestAngle = 5.0;
            long own = com.yourname.radaraddon.radar.ScanContext.ownShipId(sl, radarPos);
            long[] ownIds = com.yourname.radaraddon.radar.OwnAirframe.members(sl, own);

            for (Object ship : VS2ReflectionHelper.getAllShips(sl)) {
                if (com.yourname.radaraddon.sensor.AirframeGraph.contains(ownIds, VS2ReflectionHelper.getShipId(ship))) continue;
                Vec3 shipPos = VS2ReflectionHelper.getShipPos(ship);
                if (shipPos == null) continue;
                Vec3 toShip = shipPos.subtract(eye);
                double dist = toShip.length();
                if (dist < 3.0 || dist > 2000.0) continue;
                toShip = toShip.normalize();
                double dot = look.dot(toShip);
                dot = Math.max(-1.0, Math.min(1.0, dot));
                double angle = Math.toDegrees(Math.acos(dot));
                if (angle < bestAngle) {
                    bestAngle = angle;
                    bestShip = VS2ReflectionHelper.getShipId(ship);
                }
            }

            if (bestShip != 0) {
                boolean added = radar.addCandidate(bestShip);
                if (added || radar.getCandidates().contains(bestShip)) {
                    if (radar.getMode() != AirborneRadarBlockEntity.AirborneMode.TWS) {
                        radar.lock(bestShip, sl);
                        player.sendSystemMessage(Component.literal("§a头瞄锁定: Ship #" + bestShip));
                    } else {
                        if (radar.getLockedShipIds().isEmpty()) radar.lock(bestShip, sl);
                        player.sendSystemMessage(Component.literal("§a头瞄捕获: Ship #" + bestShip + " 已加入跟踪列表"));
                    }
                } else {
                    player.sendSystemMessage(Component.literal("§c跟踪列表已满"));
                }
            } else {
                player.sendSystemMessage(Component.literal("§c头瞄扫描: 未检测到目标"));
            }
        });
        ctx.get().setPacketHandled(true);
    }
}