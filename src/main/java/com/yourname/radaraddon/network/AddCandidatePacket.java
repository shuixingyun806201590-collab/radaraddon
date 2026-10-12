package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class AddCandidatePacket {
    public final BlockPos pos;
    public final long shipId;
    public final boolean quiet;

    public AddCandidatePacket(BlockPos pos, long shipId) {
        this(pos, shipId, false);
    }

    public AddCandidatePacket(BlockPos pos, long shipId, boolean quiet) {
        this.pos = pos;
        this.shipId = shipId;
        this.quiet = quiet;
    }

    public static void encode(AddCandidatePacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.pos);
        buf.writeLong(pkt.shipId);
        buf.writeBoolean(pkt.quiet);
    }

    public static AddCandidatePacket decode(FriendlyByteBuf buf) {
        return new AddCandidatePacket(buf.readBlockPos(), buf.readLong(), buf.readBoolean());
    }

    public static void handle(AddCandidatePacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            var sender = ctx.get().getSender();
            if (sender == null) return;
            var level = sender.level();
            if (level == null || level.isClientSide) return;
            BlockEntity be = com.yourname.radaraddon.world.ExistingBlockEntities.radarAction(sender, pkt.pos);
            if (!com.yourname.radaraddon.world.ExistingBlockEntities.radarActionNear(sender, pkt.pos, be)) return;
            if (be instanceof AirborneRadarBlockEntity radar) {
                boolean added = radar.addCandidate(pkt.shipId);
                if (!pkt.quiet) {
                    if (added) {
                        sender.sendSystemMessage(Component.literal("§a目标 #" + pkt.shipId + " 已加入跟踪列表"));
                    } else {
                        sender.sendSystemMessage(Component.literal("§c跟踪列表已满或目标已存在"));
                    }
                }
            }
        });
        ctx.get().setPacketHandled(true);
    }
}