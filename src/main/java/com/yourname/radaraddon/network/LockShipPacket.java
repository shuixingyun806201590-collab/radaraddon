package com.yourname.radaraddon.network;

import com.yourname.radaraddon.DataLinkRegistry;
import com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity;
import com.yourname.radaraddon.navalfc.NavalFcSlewBridge;
import com.yourname.radaraddon.radar.ScanContext;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class LockShipPacket {
    public final BlockPos sourcePos;
    public final long shipId;

    public LockShipPacket(BlockPos sourcePos, long shipId) {
        this.sourcePos = sourcePos;
        this.shipId = shipId;
    }

    public static void encode(LockShipPacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.sourcePos);
        buf.writeLong(pkt.shipId);
    }

    public static LockShipPacket decode(FriendlyByteBuf buf) {
        return new LockShipPacket(buf.readBlockPos(), buf.readLong());
    }

    public static void handle(LockShipPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer sender = ctx.get().getSender();
            if (sender == null) return;
            var level = sender.level();
            if (level == null) return;
            // 先判操作距离，超距不扫 64×32×64。失败与没找到火控同一句。
            boolean nearSource = NetworkGuards.allowSensorC2S(sender, pkt.sourcePos);
            if (!nearSource) {
                sender.sendSystemMessage(Component.literal("附近没有找到火控雷达"));
                ack(sender, pkt, false, "NO FC NEARBY");
                return;
            }
            TrackingRadarBlockEntity nearest = findTracking(level, pkt.sourcePos);
            boolean nearResolved = nearest != null
                    && NetworkGuards.allowSensorC2S(sender, nearest.getBlockPos());
            if (!SensorC2SGate.allow(nearSource, nearResolved)) {
                nearest = null;
            }

            if (nearest != null) {
                if (pkt.shipId == 0) {
                    nearest.unlock();
                    sender.sendSystemMessage(Component.literal("火控雷达已解锁"));
                    ack(sender, pkt, false, "UNLOCK");
                } else {
                    nearest.addToQueue(pkt.shipId);
                    if (nearest.isLocked() && nearest.getLockedShipId() != pkt.shipId) {
                        nearest.unlock();
                    }
                    String msg;
                    if (!nearest.isLocked()) {
                        nearest.lock(pkt.shipId, sender);
                        if (nearest.isLocked() && nearest.getLockedShipId() == pkt.shipId) {
                            msg = "LOCK #" + pkt.shipId;
                            sender.sendSystemMessage(Component.literal("已锁定目标 #" + pkt.shipId));
                            ack(sender, pkt, true, suffixChannel(sender, nearest, msg));
                        } else {
                            sender.sendSystemMessage(Component.literal("未能锁定 #" + pkt.shipId + "：无天线、超距或地形遮挡"));
                            ack(sender, pkt, false, "LOCK FAIL");
                        }
                    } else {
                        msg = "QUEUE #" + pkt.shipId;
                        sender.sendSystemMessage(Component.literal("目标 #" + pkt.shipId + " 已是当前锁定"));
                        ack(sender, pkt, true, suffixChannel(sender, nearest, msg));
                    }
                }
            } else {
                sender.sendSystemMessage(Component.literal("附近没有找到火控雷达"));
                ack(sender, pkt, false, "NO FC NEARBY");
            }
        });
        ctx.get().setPacketHandled(true);
    }

    private static String suffixChannel(ServerPlayer sender, TrackingRadarBlockEntity nearest, String msg) {
        String ch = nearest.getLinkedChannel();
        if (ch == null) ch = "";
        if (!(sender.level() instanceof ServerLevel sl)) return msg;
        String shortCh = DataLinkRegistry.displayName(sl, ch);
        return shortCh.isEmpty() ? msg : msg + " → " + shortCh;
    }

    /** 火控台本身、同船 LIVE_FCR、已 tick 的火控；最后才扫已有 BE（不新建）。 */
    private static TrackingRadarBlockEntity findTracking(Level level, BlockPos source) {
        BlockEntity atSource = ExistingBlockEntities.sensorAt(level, source);
        if (atSource instanceof TrackingRadarBlockEntity track) {
            return track;
        }
        if (level instanceof ServerLevel sl) {
            for (var d : NavalFcSlewBridge.handoffDests(sl, source)) {
                if (d.kind() != NavalFcSlewBridge.HandoffDest.FCR) continue;
                BlockEntity be = ExistingBlockEntities.sensorAt(sl, d.pos());
                if (be instanceof TrackingRadarBlockEntity track) return track;
            }
            long sid = ScanContext.ownShipId(sl, source);
            TrackingRadarBlockEntity best = null;
            double bestD = Double.MAX_VALUE;
            for (TrackingRadarBlockEntity t : TrackingRadarBlockEntity.getActiveRadars(sl)) {
                if (t == null || t.isRemoved() || t.getLevel() != sl) continue;
                long ts = ScanContext.ownShipId(sl, t.getBlockPos());
                if (sid != 0L && ts == sid) return t;
                double dist = source.distSqr(t.getBlockPos());
                if (dist < bestD) {
                    bestD = dist;
                    best = t;
                }
            }
            if (best != null && bestD <= 96.0 * 96.0) return best;
        }
        TrackingRadarBlockEntity[] found = {null};
        double[] nd = {Double.MAX_VALUE};
        ExistingBlockEntities.forEach(level, source, 64, 32, 64, be -> {
            if (!(be instanceof TrackingRadarBlockEntity t) || t.isRemoved()) return;
            double dist = source.distSqr(t.getBlockPos());
            if (dist < nd[0]) {
                nd[0] = dist;
                found[0] = t;
            }
        });
        return found[0];
    }

    private static void ack(ServerPlayer sender, LockShipPacket pkt, boolean ok, String msg) {
        if (sender.level() instanceof ServerLevel) {
            RadarAddonNetwork.sendToClient(sender, new HandoffAckPacket(pkt.sourcePos, pkt.shipId, ok, msg));
        }
    }
}
