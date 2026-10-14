package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.ESMBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class ToggleJammingPacket {
    public final BlockPos pos;
    public final boolean start;

    public ToggleJammingPacket(BlockPos pos, boolean start) {
        this.pos = pos;
        this.start = start;
    }

    public static void encode(ToggleJammingPacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.pos);
        buf.writeBoolean(pkt.start);
    }

    public static ToggleJammingPacket decode(FriendlyByteBuf buf) {
        return new ToggleJammingPacket(buf.readBlockPos(), buf.readBoolean());
    }

    public static void handle(ToggleJammingPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> apply(ctx.get().getSender(), pkt.pos, pkt.start));
        ctx.get().setPacketHandled(true);
    }

    public static void apply(ServerPlayer sender, BlockPos pos, boolean start) {
        if (sender == null) return;
        if (!NetworkGuards.allowSensorC2S(sender, pos)) return;
        var level = sender.level();
        if (level == null || level.isClientSide) return;
        BlockEntity be = level.getBlockEntity(pos);
        if (be instanceof ESMBlockEntity esm) {
            if (start) esm.startJamming();
            else esm.stopJammingManual();
        }
    }
}