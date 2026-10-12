package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.SearchRadarBlockEntity;
import com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class SetRadarModePacket {
    private final BlockPos pos;
    private final String mode;
    private final boolean isTracking;

    public SetRadarModePacket(BlockPos pos, String mode, boolean isTracking) {
        this.pos = pos; this.mode = mode; this.isTracking = isTracking;
    }

    public static void encode(SetRadarModePacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.pos);
        buf.writeUtf(pkt.mode, 16);
        buf.writeBoolean(pkt.isTracking);
    }

    public static SetRadarModePacket decode(FriendlyByteBuf buf) {
        return new SetRadarModePacket(buf.readBlockPos(), buf.readUtf(16), buf.readBoolean());
    }

    public static void handle(SetRadarModePacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            var sender = ctx.get().getSender();
            if (sender == null || !NetworkGuards.allowSensorC2S(sender, pkt.pos)) return;
            ServerLevel level = sender.serverLevel();
            BlockEntity be = com.yourname.radaraddon.world.ExistingBlockEntities.sensorAt(level, pkt.pos);
            if (be == null) return;
            try {
                if (pkt.isTracking) {
                    if (be instanceof TrackingRadarBlockEntity tr) {
                        tr.setTrackMode(TrackingRadarBlockEntity.TrackMode.valueOf(pkt.mode));
                    }
                } else if (be instanceof SearchRadarBlockEntity sr) {
                    sr.setRadarMode(SearchRadarBlockEntity.RadarMode.valueOf(pkt.mode));
                }
            } catch (IllegalArgumentException ignored) {
                // 非法枚举值来自伪造包；静默拒绝，不让网络线程断开正常玩家。
            }
        });
        ctx.get().setPacketHandled(true);
    }
}