package com.yourname.radaraddon.network;

import com.yourname.radaraddon.VirtualTargetRegistry;
import com.yourname.radaraddon.block.entity.CoordinateDesignatorBlockEntity;
import com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity;
import com.yourname.radaraddon.navalfc.NavalFcActions;
import com.yourname.radaraddon.navalfc.NavalFcSlewBridge;
import com.yourname.radaraddon.radar.AntennaIndex;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class SendManualToTrackingPacket {
    public final BlockPos pos;

    public SendManualToTrackingPacket(BlockPos pos) {
        this.pos = pos;
    }

    public static void encode(SendManualToTrackingPacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.pos);
    }

    public static SendManualToTrackingPacket decode(FriendlyByteBuf buf) {
        return new SendManualToTrackingPacket(buf.readBlockPos());
    }

    public static void handle(SendManualToTrackingPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            var sender = ctx.get().getSender();
            if (sender == null) return;
            if (!(sender.level() instanceof ServerLevel sl)) return;
            if (!NetworkGuards.requireNearBlock(sender, pkt.pos)) return;
            BlockEntity be = AntennaIndex.existingBlockEntity(sl, pkt.pos);
            if (!(be instanceof CoordinateDesignatorBlockEntity designator)) return;
            Vec3 target = designator.getDesignatedPos();
            if (target == null || target.lengthSqr() < 1) {
                sender.sendSystemMessage(Component.literal("§c垂发目标指示器：未设定坐标"));
                return;
            }
            long own = NavalFcSlewBridge.shipIdAt(sl, pkt.pos);
            long ship = designator.getDesignatedShipId();
            if (ship != 0L) {
                NavalFcActions.setCueShip(sl, own, ship);
            } else {
                NavalFcActions.setCuePoint(sl, own, target);
            }
            int count = 0;
            var dests = NavalFcSlewBridge.handoffDests(sl, pkt.pos);
            if (dests != null) {
                for (var d : dests) {
                    if (d == null || d.kind() != NavalFcSlewBridge.HandoffDest.FCR) continue;
                    BlockEntity checkBe = AntennaIndex.existingBlockEntity(sl, d.pos());
                    if (!(TrackingRadarBlockEntity.of(checkBe) instanceof TrackingRadarBlockEntity radar)) continue;
                    long lockId = ship;
                    if (lockId == 0L) {
                        lockId = VirtualTargetRegistry.createVirtualTarget(sl, pkt.pos, target);
                        designator.setManualVirtualId(lockId);
                    }
                    radar.addToQueue(lockId);
                    if (!radar.isLocked()) {
                        radar.lock(lockId);
                    }
                    count++;
                }
            }
            sender.sendSystemMessage(Component.literal(
                    "§a垂发目标指示器：已交给射击计算机"
                            + (count > 0 ? "及 " + count + " 个火控雷达" : "")
            ));
        });
        ctx.get().setPacketHandled(true);
    }
}
