package com.yourname.radaraddon.network;

import com.yourname.radaraddon.VirtualTargetRegistry;
import com.yourname.radaraddon.block.entity.CoordinateDesignatorBlockEntity;
import com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity;
import com.yourname.radaraddon.navalfc.NavalFcActions;
import com.yourname.radaraddon.navalfc.NavalFcFireNet;
import com.yourname.radaraddon.navalfc.NavalFcSlewBridge;
import com.yourname.radaraddon.radar.AntennaIndex;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 搜索雷达 / 坐标指示器 TO 火控 / 计算机。 */
public class SensorHandoffPacket {
    public final BlockPos sourcePos;
    public final long shipId;
    public final byte kind;
    public final BlockPos destPos;

    public SensorHandoffPacket(BlockPos sourcePos, long shipId, byte kind, BlockPos destPos) {
        this.sourcePos = sourcePos;
        this.shipId = shipId;
        this.kind = kind;
        this.destPos = destPos != null ? destPos : BlockPos.ZERO;
    }

    public static void encode(SensorHandoffPacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.sourcePos);
        buf.writeLong(p.shipId);
        buf.writeByte(p.kind);
        buf.writeBlockPos(p.destPos);
    }

    public static SensorHandoffPacket decode(FriendlyByteBuf buf) {
        return new SensorHandoffPacket(buf.readBlockPos(), buf.readLong(), buf.readByte(), buf.readBlockPos());
    }

    public static void handle(SensorHandoffPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer sender = ctx.get().getSender();
            if (sender == null || !(sender.level() instanceof ServerLevel sl)) return;
            if (!NetworkGuards.requireNearBlock(sender, pkt.sourcePos)) return;
            BlockEntity sourceBe = AntennaIndex.existingBlockEntity(sl, pkt.sourcePos);
            CoordinateDesignatorBlockEntity designator = sourceBe instanceof CoordinateDesignatorBlockEntity d ? d : null;
            if (pkt.kind == NavalFcSlewBridge.HandoffDest.COMP) {
                long own = NavalFcSlewBridge.shipIdAt(sl, pkt.sourcePos);
                if (own == 0L) {
                    sender.sendSystemMessage(Component.literal("传感器不在船上"));
                    ack(sender, pkt, false, "NO SHIP");
                    return;
                }
                long destShip = NavalFcSlewBridge.shipIdAt(sl, pkt.destPos);
                if (destShip == 0L) destShip = NavalFcSlewBridge.shipIdForConsole(pkt.destPos);
                if (destShip == 0L) destShip = own;
                if (destShip != own && !NavalFcFireNet.allows(sl, own, destShip)) {
                    sender.sendSystemMessage(Component.literal("友舰不在射击数据链内"));
                    ack(sender, pkt, false, "NO NET");
                    return;
                }
                long tgtShip = pkt.shipId;
                if (tgtShip == 0L && designator != null) tgtShip = designator.getDesignatedShipId();
                if (tgtShip != 0L) {
                    NavalFcActions.setCueShip(sl, destShip, tgtShip);
                    String where = destShip == own ? "射击计算机" : ("友舰计算机 " + NavalFcFireNet.callsign(sl, destShip));
                    sender.sendSystemMessage(Component.literal("已交给" + where + " #" + tgtShip));
                    ack(sender, pkt, true, destShip == own ? "TO COMP #" + tgtShip : "TO DL");
                    return;
                }
                Vec3 gps = designator != null ? designator.getDesignatedPos() : null;
                if (gps == null || gps.lengthSqr() < 1) {
                    ack(sender, pkt, false, "NO TGT");
                    return;
                }
                NavalFcActions.setCuePoint(sl, destShip, gps);
                sender.sendSystemMessage(Component.literal("已交给射击计算机 GPS"));
                ack(sender, pkt, true, "TO COMP GPS");
                return;
            }
            BlockEntity be = AntennaIndex.existingBlockEntity(sl, pkt.destPos);
            TrackingRadarBlockEntity track = TrackingRadarBlockEntity.of(be) instanceof TrackingRadarBlockEntity t ? t : null;
            if (track == null) {
                sender.sendSystemMessage(Component.literal("附近没有火控雷达"));
                ack(sender, pkt, false, "NO FC");
                return;
            }
            long lockId = pkt.shipId;
            if (lockId == 0L && designator != null) lockId = designator.getDesignatedShipId();
            if (lockId == 0L && designator != null) {
                Vec3 gps = designator.getDesignatedPos();
                if (gps == null || gps.lengthSqr() < 1) {
                    track.unlock();
                    ack(sender, pkt, false, "UNLOCK");
                    return;
                }
                lockId = VirtualTargetRegistry.createVirtualTarget(sl, pkt.sourcePos, gps);
                designator.setManualVirtualId(lockId);
            }
            if (lockId == 0) {
                track.unlock();
                ack(sender, pkt, false, "UNLOCK");
            } else {
                track.addToQueue(lockId);
                if (track.isLocked() && track.getLockedShipId() != lockId) {
                    track.unlock();
                }
                if (!track.isLocked()) {
                    track.lock(lockId);
                    if (track.isLocked() && track.getLockedShipId() == lockId) {
                        sender.sendSystemMessage(Component.literal("已锁定目标 #" + lockId));
                        ack(sender, pkt, true, "LOCK #" + lockId);
                    } else {
                        sender.sendSystemMessage(Component.literal("未能锁定 #" + lockId + "：无天线、超距或地形遮挡"));
                        ack(sender, pkt, false, "LOCK FAIL");
                    }
                } else {
                    ack(sender, pkt, true, "QUEUE #" + lockId);
                }
            }
        });
        ctx.get().setPacketHandled(true);
    }

    private static void ack(ServerPlayer sender, SensorHandoffPacket pkt, boolean ok, String msg) {
        RadarAddonNetwork.sendToClient(sender, new HandoffAckPacket(pkt.sourcePos, pkt.shipId, ok, msg));
    }
}
