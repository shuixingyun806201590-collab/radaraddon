package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.LaserTargetingPodBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 客户端 → 服务端：从选定挂架发射激光制导弹 */
public class LaserPodFirePacket {
    public final BlockPos pos;

    public LaserPodFirePacket(BlockPos pos) {
        this.pos = pos;
    }

    public static void encode(LaserPodFirePacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.pos);
    }

    public static LaserPodFirePacket decode(FriendlyByteBuf buf) {
        return new LaserPodFirePacket(buf.readBlockPos());
    }

    public static void handle(LaserPodFirePacket pkt, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context c = ctx.get();
        c.enqueueWork(() -> {
            ServerPlayer player = c.getSender();
            if (player == null) return;
            LaserTargetingPodBlockEntity pod = com.yourname.radaraddon.wingman.WingmanLaserBridge.require(player, pkt.pos);
            if (pod == null || pod.eo().hasSession() || pod instanceof com.yourname.radaraddon.eo.EoWingmanDevice) return;
            var station = com.yourname.radaraddon.wingman.WingmanPilotIndex.stationOf(player.getUUID());
            var wm = station != null
                    ? com.yourname.radaraddon.wingman.WingmanOps.resolveWingman(player.serverLevel(), player, station)
                    : com.yourname.radaraddon.wingman.DroneStationIndex.findWingman(player.serverLevel(), pkt.pos);
            if (wm != null && wm.podProfile() == com.yourname.radaraddon.wingman.WingmanPodProfile.CRUISE) {
                wm.setPodProfile(com.yourname.radaraddon.wingman.WingmanPodProfile.STRIKE);
            }
            String msg = pod.tryFireSelectedRack(player);
            if (msg != null) {
                player.displayClientMessage(Component.literal(msg), true);
                RadarAddonNetwork.sendToClient(player, new LaserPodFeedbackPacket(msg));
            }
        });
        c.setPacketHandled(true);
    }
}
