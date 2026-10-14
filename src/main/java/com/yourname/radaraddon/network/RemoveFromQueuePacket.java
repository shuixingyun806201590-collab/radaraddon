package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class RemoveFromQueuePacket {
    public final BlockPos pos;
    public final long shipId;

    public RemoveFromQueuePacket(BlockPos pos, long shipId) {
        this.pos = pos;
        this.shipId = shipId;
    }

    public static void encode(RemoveFromQueuePacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.pos);
        buf.writeLong(pkt.shipId);
    }

    public static RemoveFromQueuePacket decode(FriendlyByteBuf buf) {
        return new RemoveFromQueuePacket(buf.readBlockPos(), buf.readLong());
    }

    public static void handle(RemoveFromQueuePacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            var sender = ctx.get().getSender();
            if (sender == null) return;
            var level = sender.level();
            if (level == null || level.isClientSide) return;
            if (!NetworkGuards.allowSensorC2S(sender, pkt.pos)) return;
            BlockEntity be = level.getBlockEntity(pkt.pos);
            if (be instanceof TrackingRadarBlockEntity radar) {
                radar.removeFromQueue(pkt.shipId);
                sender.sendSystemMessage(Component.literal("已从火控队列移除目标 #" + pkt.shipId));
            }
        });
        ctx.get().setPacketHandled(true);
    }
}