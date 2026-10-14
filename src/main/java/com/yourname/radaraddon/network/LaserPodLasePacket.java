package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.LaserTargetingPodBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 客户端 → 服务端：开关激光照射（准星线控光斑，无需先锁定） */
public class LaserPodLasePacket {
    public final BlockPos pos;
    public final boolean lasing;

    public LaserPodLasePacket(BlockPos pos, boolean lasing) {
        this.pos = pos;
        this.lasing = lasing;
    }

    public static void encode(LaserPodLasePacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.pos);
        buf.writeBoolean(p.lasing);
    }

    public static LaserPodLasePacket decode(FriendlyByteBuf buf) {
        return new LaserPodLasePacket(buf.readBlockPos(), buf.readBoolean());
    }

    public static void handle(LaserPodLasePacket pkt, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context c = ctx.get();
        c.enqueueWork(() -> {
            ServerPlayer player = c.getSender();
            if (player == null) return;
            LaserTargetingPodBlockEntity pod = com.yourname.radaraddon.wingman.WingmanLaserBridge.require(player, pkt.pos);
            if (pod == null || pod.eo().hasSession() || pod instanceof com.yourname.radaraddon.eo.EoWingmanDevice) return;
            pod.setLasing(pkt.lasing);
            String msg = pkt.lasing
                    ? "§cLASE ON（光斑跟随准星）"
                    : "§7LASE OFF";
            player.displayClientMessage(Component.literal(msg), true);
            RadarAddonNetwork.sendToClient(player, new LaserPodFeedbackPacket(msg));
            if (pkt.lasing && player.level() instanceof net.minecraft.server.level.ServerLevel sl
                    && pod.getAimPoint() != null && pod.getAimRange() > 8.0) {
                com.yourname.radaraddon.airborne.AirborneCrewBus.onPodLasePoint(sl, pkt.pos, pod.getAimPoint());
            }
        });
        c.setPacketHandled(true);
    }
}
