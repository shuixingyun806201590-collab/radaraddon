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
import org.jetbrains.annotations.Nullable;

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
        ctx.get().enqueueWork(() -> serverHandle(ctx.get().getSender(), pkt.sourcePos, pkt.shipId));
        ctx.get().setPacketHandled(true);
    }

    /** 包的服务端逻辑（玩家发来）：先判操作距离，超距不扫 64×32×64。失败与没找到火控同一句。 */
    public static void serverHandle(@Nullable ServerPlayer sender, BlockPos sourcePos, long shipId) {
        if (sender == null) return;
        var level = sender.level();
        if (level == null) return;
        boolean nearSource = NetworkGuards.allowSensorC2S(sender, sourcePos);
        if (!nearSource) {
            sender.sendSystemMessage(Component.literal("附近没有找到火控雷达"));
            ack(sender, sourcePos, shipId, false, "NO FC NEARBY");
            return;
        }
        handOff(level, sourcePos, shipId, sender);
    }

    /**
     * 把 shipId 交给 source 附近的火控（0 = 解锁），返回是否成功（同回执 ok）。
     * sender 非空：火控也要在他操作距离内，并照旧发聊天与回执；sender 为空（操作台 set.send_fcr，PL-008 D3b）：
     * 调用方已判过操作权限，只做查找与锁定，不发消息。
     */
    public static boolean handOff(Level level, BlockPos sourcePos, long shipId, @Nullable ServerPlayer sender) {
        if (level == null) return false;
        TrackingRadarBlockEntity nearest = findTracking(level, sourcePos);
        if (sender != null) {
            boolean nearResolved = nearest != null
                    && NetworkGuards.allowSensorC2S(sender, nearest.getBlockPos());
            if (!SensorC2SGate.allow(true, nearResolved)) {
                nearest = null;
            }
        }

        if (nearest != null) {
            if (shipId == 0) {
                nearest.unlock();
                tell(sender, "火控雷达已解锁");
                ack(sender, sourcePos, shipId, false, "UNLOCK");
                return false;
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
                        tell(sender, "已锁定目标 #" + shipId);
                        ack(sender, sourcePos, shipId, true, suffixChannel(sender, nearest, msg));
                        return true;
                    } else {
                        tell(sender, "未能锁定 #" + shipId + "：无天线、超距或地形遮挡");
                        ack(sender, sourcePos, shipId, false, "LOCK FAIL");
                        return false;
                    }
                } else {
                    msg = "QUEUE #" + shipId;
                    tell(sender, "目标 #" + shipId + " 已是当前锁定");
                    ack(sender, sourcePos, shipId, true, suffixChannel(sender, nearest, msg));
                    return true;
                }
            }
        } else {
            tell(sender, "附近没有找到火控雷达");
            ack(sender, sourcePos, shipId, false, "NO FC NEARBY");
            return false;
        }
    }

    private static void tell(@Nullable ServerPlayer sender, String text) {
        if (sender != null) sender.sendSystemMessage(Component.literal(text));
    }

    private static String suffixChannel(@Nullable ServerPlayer sender, TrackingRadarBlockEntity nearest, String msg) {
        if (sender == null) return msg;
        String ch = nearest.getLinkedChannel();
        if (ch == null) ch = "";
        if (!(sender.level() instanceof ServerLevel sl)) return msg;
        String shortCh = DataLinkRegistry.displayName(sl, ch);
        return shortCh.isEmpty() ? msg : msg + " → " + shortCh;
    }

    /** 火控台本身、同船 LIVE_FCR、已 tick 的火控；最后才扫已有 BE（不新建）。 */
    private static TrackingRadarBlockEntity findTracking(Level level, BlockPos source) {
        BlockEntity atSource = ExistingBlockEntities.sensorAt(level, source);
        if (TrackingRadarBlockEntity.of(atSource) instanceof TrackingRadarBlockEntity track) {
            return track;
        }
        if (level instanceof ServerLevel sl) {
            for (var d : NavalFcSlewBridge.handoffDests(sl, source)) {
                if (d.kind() != NavalFcSlewBridge.HandoffDest.FCR) continue;
                BlockEntity be = ExistingBlockEntities.sensorAt(sl, d.pos());
                if (TrackingRadarBlockEntity.of(be) instanceof TrackingRadarBlockEntity track) return track;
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
            if (!(TrackingRadarBlockEntity.of(be) instanceof TrackingRadarBlockEntity t) || t.isRemoved()) return;
            double dist = source.distSqr(t.getBlockPos());
            if (dist < nd[0]) {
                nd[0] = dist;
                found[0] = t;
            }
        });
        return found[0];
    }

    private static void ack(@Nullable ServerPlayer sender, BlockPos sourcePos, long shipId, boolean ok, String msg) {
        if (sender != null && sender.level() instanceof ServerLevel) {
            RadarAddonNetwork.sendToClient(sender, new HandoffAckPacket(sourcePos, shipId, ok, msg));
        }
    }
}
