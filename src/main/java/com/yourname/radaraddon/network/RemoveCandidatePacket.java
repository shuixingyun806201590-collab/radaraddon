package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class RemoveCandidatePacket {
    public final BlockPos pos;
    public final long shipId;

    public RemoveCandidatePacket(BlockPos pos, long shipId) {
        this.pos = pos;
        this.shipId = shipId;
    }

    public static void encode(RemoveCandidatePacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.pos);
        buf.writeLong(pkt.shipId);
    }

    public static RemoveCandidatePacket decode(FriendlyByteBuf buf) {
        return new RemoveCandidatePacket(buf.readBlockPos(), buf.readLong());
    }

    public static void handle(RemoveCandidatePacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            var sender = ctx.get().getSender();
            if (sender == null) return;
            var level = sender.level();
            if (level == null || level.isClientSide) return;
            BlockEntity be = com.yourname.radaraddon.world.ExistingBlockEntities.radarAction(sender, pkt.pos);
            if (!com.yourname.radaraddon.world.ExistingBlockEntities.radarActionNear(sender, pkt.pos, be)) return;
            if (be instanceof AirborneRadarBlockEntity radar) {
                radar.removeCandidate(pkt.shipId);
                sender.sendSystemMessage(Component.literal("§c目标 #" + pkt.shipId + " 已从跟踪列表移除"));
            }
        });
        ctx.get().setPacketHandled(true);
    }
}