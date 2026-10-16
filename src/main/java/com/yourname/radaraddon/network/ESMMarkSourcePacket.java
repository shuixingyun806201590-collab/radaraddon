package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.ESMBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class ESMMarkSourcePacket {
    public final BlockPos pos;

    public ESMMarkSourcePacket(BlockPos pos) {
        this.pos = pos;
    }

    public static void encode(ESMMarkSourcePacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.pos);
    }

    public static ESMMarkSourcePacket decode(FriendlyByteBuf buf) {
        return new ESMMarkSourcePacket(buf.readBlockPos());
    }

    public static void handle(ESMMarkSourcePacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            var sender = ctx.get().getSender();
            if (sender == null) return;
            var level = sender.level();
            if (level == null || level.isClientSide) return;
            if (!NetworkGuards.allowSensorC2S(sender, pkt.pos)) return;
            BlockEntity be = level.getBlockEntity(pkt.pos);
            if (be instanceof ESMBlockEntity esm) {
                esm.markRadarSource(sender);
            }
        });
        ctx.get().setPacketHandled(true);
    }
}