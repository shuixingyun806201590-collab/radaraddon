package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.LaserTargetingPodBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class ExitLaserPodPacket {
    public final BlockPos pos;

    public ExitLaserPodPacket(BlockPos pos) {
        this.pos = pos;
    }

    public static void encode(ExitLaserPodPacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.pos);
    }

    public static ExitLaserPodPacket decode(FriendlyByteBuf buf) {
        return new ExitLaserPodPacket(buf.readBlockPos());
    }

    public static void handle(ExitLaserPodPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context c = ctx.get();
        c.enqueueWork(() -> {
            if (c.getDirection().getReceptionSide().isClient()) {
                SafeClientDispatch.run("exitLaserPod", ExitLaserPodPacket.class, pkt);
                return;
            }
            ServerPlayer player = c.getSender();
            if (player == null) return;
            net.minecraft.core.BlockPos station = com.yourname.radaraddon.wingman.WingmanPilotIndex.stationOf(player.getUUID());
            boolean wasEo = com.yourname.radaraddon.wingman.WingmanPilotIndex.localPodOf(player.getUUID()) != null;
            com.yourname.radaraddon.wingman.WingmanLaserBridge.clearUser(player, pkt.pos);
            if (wasEo) {
                net.minecraft.core.BlockPos open = station != null ? station : pkt.pos;
                com.yourname.radaraddon.wingman.DroneStationBlock.openGui(player, open);
            }
        });
        c.setPacketHandled(true);
    }
}
