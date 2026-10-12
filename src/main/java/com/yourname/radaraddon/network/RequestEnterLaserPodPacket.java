package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 机载雷达 GUI → 进入本船激光吊舱 EO。 */
public class RequestEnterLaserPodPacket {
    public final BlockPos radarPos;

    public RequestEnterLaserPodPacket(BlockPos radarPos) {
        this.radarPos = radarPos;
    }

    public static void encode(RequestEnterLaserPodPacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.radarPos);
    }

    public static RequestEnterLaserPodPacket decode(FriendlyByteBuf buf) {
        return new RequestEnterLaserPodPacket(buf.readBlockPos());
    }

    public static void handle(RequestEnterLaserPodPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer player = ctx.get().getSender();
            if (player == null) return;
            if (!NetworkGuards.requireNearBlock(player, pkt.radarPos, NetworkGuards.DEFAULT_BLOCK_RANGE)) return;
            BlockEntity be = player.level().getBlockEntity(pkt.radarPos);
            if (be instanceof com.yourname.radaraddon.wingman.DroneStationBlockEntity
                    && player.level() instanceof net.minecraft.server.level.ServerLevel sl) {
                com.yourname.radaraddon.wingman.WingmanOps.tryEnterEo(sl, player, pkt.radarPos);
                return;
            }
            if (be instanceof AirborneRadarBlockEntity radar) {
                radar.tryEnterLaserPod(player);
            } else if (be instanceof com.yourname.radaraddon.block.entity.AirborneFcrBlockEntity fcr) {
                fcr.tryEnterLaserPod(player);
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
