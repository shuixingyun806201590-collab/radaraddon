package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import com.yourname.radaraddon.radar.SensorIdlePower;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class ToggleHeadTrackPacket {
    public final BlockPos pos;
    public final boolean enabled;

    public ToggleHeadTrackPacket(BlockPos pos, boolean enabled) {
        this.pos = pos; this.enabled = enabled;
    }

    public static void encode(ToggleHeadTrackPacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.pos);
        buf.writeBoolean(pkt.enabled);
    }

    public static ToggleHeadTrackPacket decode(FriendlyByteBuf buf) {
        return new ToggleHeadTrackPacket(buf.readBlockPos(), buf.readBoolean());
    }

    public static void handle(ToggleHeadTrackPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer player = ctx.get().getSender();
            if (player == null) return;
            BlockEntity be = com.yourname.radaraddon.world.ExistingBlockEntities.sensorFor(player, pkt.pos);
            if (be == null || !(be.getLevel() instanceof net.minecraft.server.level.ServerLevel owner)) return;
            if (!com.yourname.radaraddon.vs2.ShipBlockAccess.isPlayerNear(
                    player, owner, be.getBlockPos(), NetworkGuards.SENSOR_WATCH_RANGE)) return;
            if (be instanceof AirborneRadarBlockEntity radar) {
                radar.setHeadTrackEnabled(pkt.enabled, player.getUUID());
                if (pkt.enabled) SensorIdlePower.wake(owner, be.getBlockPos());
            } else if (be instanceof com.yourname.radaraddon.block.entity.AirborneFcrBlockEntity fcr) {
                fcr.setHeadTrackEnabled(pkt.enabled, player.getUUID());
                if (pkt.enabled) SensorIdlePower.wake(owner, be.getBlockPos());
            }
        });
        ctx.get().setPacketHandled(true);
    }
}