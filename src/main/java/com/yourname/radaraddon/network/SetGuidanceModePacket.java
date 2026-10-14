package com.yourname.radaraddon.network;

import com.yourname.radaraddon.GuidanceMode;
import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class SetGuidanceModePacket {
    public final BlockPos pos;
    public final String mode;
    public final boolean isTracking;

    public SetGuidanceModePacket(BlockPos pos, String mode, boolean isTracking) {
        this.pos = pos; this.mode = mode; this.isTracking = isTracking;
    }

    public static void encode(SetGuidanceModePacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.pos);
        buf.writeUtf(pkt.mode, 16);
        buf.writeBoolean(pkt.isTracking);
    }

    public static SetGuidanceModePacket decode(FriendlyByteBuf buf) {
        return new SetGuidanceModePacket(buf.readBlockPos(), buf.readUtf(16), buf.readBoolean());
    }

    public static void handle(SetGuidanceModePacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            var sender = ctx.get().getSender();
            if (sender == null) return;
            var level = sender.level();
            if (level == null || level.isClientSide) return;
            BlockEntity be;
            if (pkt.isTracking) {
                if (!NetworkGuards.allowSensorC2S(sender, pkt.pos)) return;
                be = level.getBlockEntity(pkt.pos);
            } else {
                // 机载雷达：与其它机载雷达操作包一致（已开菜单 / 画面观看者 / 近距）
                be = com.yourname.radaraddon.world.ExistingBlockEntities.radarAction(sender, pkt.pos);
                if (!com.yourname.radaraddon.world.ExistingBlockEntities.radarActionNear(sender, pkt.pos, be)) return;
            }
            GuidanceMode mode = GuidanceMode.fromString(pkt.mode);
            if (pkt.isTracking && be instanceof TrackingRadarBlockEntity radar) {
                radar.setGuidanceMode(mode);
            } else if (!pkt.isTracking && be instanceof AirborneRadarBlockEntity radar) {
                radar.setGuidanceMode(mode);
            }
        });
        ctx.get().setPacketHandled(true);
    }
}