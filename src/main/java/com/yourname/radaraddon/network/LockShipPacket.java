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
        ctx.get().enqueueWork(() -> apply(ctx.get().getSender(), pkt.sourcePos, pkt.shipId));
        ctx.get().setPacketHandled(true);
    }

    public static void apply(ServerPlayer sender, BlockPos sourcePos, long shipId) {
        if (sender == null) return;
        if (!NetworkGuards.allowSensorC2S(sender, sourcePos)) return;
        var level = sender.level();
        if (level == null) return;

        TrackingRadarBlockEntity nearest = findTracking(level, sourcePos);
        LockShipPacket ackPkt = new LockShipPacket(sourcePos, shipId);

        if (nearest != null) {
            if (shipId == 0) {
                nearest.unlock();
                sender.sendSystemMessage(Component.literal("火控雷达已解锁"));
                ack(sender, ackPkt, false, "UNLOCK");
            } else {
                nearest.addToQueue(shipId);
                if (nearest.isLocked() && nearest.getLockedShipId() != shipId) {
                    nearest.unlock();
                }
                String msg;
                if (!nearest.isLocked()) {
                    nearest.lock(shipId, sender);
                    if (nearest.isLocked() && nearest.getLockedShipId() == shipId) {
                        msg = "LOCK #" + shipId;
                        sender.sendSystemMessage(Component.literal("已锁定目标 #" + shipId));
                        ack(sender, ackPkt, true, suffixChannel(sender, nearest, msg));
                    } else {
                        sender.sendSystemMessage(Component.literal("未能锁定 #" + shipId + "：无天线、超距或地形遮挡"));
                        ack(sender, ackPkt, false, "LOCK FAIL");
                    }
                } else {
                    msg = "QUEUE #" + shipId;
                    sender.sendSystemMessage(Component.literal("目标 #" + shipId + " 已是当前锁定"));
                    ack(sender, ackPkt, true, suffixChannel(sender, nearest, msg));
                }
            }
        } else {
            sender.sendSystemMessage(Component.literal("附近没有找到火控雷达"));
            ack(sender, ackPkt, false, "NO FC NEARBY");
        }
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
