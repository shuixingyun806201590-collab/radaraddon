package com.yourname.radaraddon.network;

import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.block.entity.LaserTargetingPodBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 客户端 → 服务端：选择挂架槽位 0..63 */
public class LaserPodSelectRackPacket {
    public final BlockPos pos;
    public final int slot;

    public LaserPodSelectRackPacket(BlockPos pos, int slot) {
        this.pos = pos;
        this.slot = slot;
    }

    public static void encode(LaserPodSelectRackPacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.pos);
        buf.writeVarInt(p.slot);
    }

    public static LaserPodSelectRackPacket decode(FriendlyByteBuf buf) {
        return new LaserPodSelectRackPacket(buf.readBlockPos(), buf.readVarInt());
    }

    public static void handle(LaserPodSelectRackPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context c = ctx.get();
        c.enqueueWork(() -> {
            ServerPlayer player = c.getSender();
            if (player == null) return;
            LaserTargetingPodBlockEntity pod = com.yourname.radaraddon.wingman.WingmanLaserBridge.require(player, pkt.pos);
            if (pod == null) return;
            pod.setSelectedRackSlot(Mth.clamp(pkt.slot, 0, LaserPodRackScan.FCR_MAX_SLOTS - 1));
            pod.syncRacksToUser();
        });
        c.setPacketHandled(true);
    }
}
