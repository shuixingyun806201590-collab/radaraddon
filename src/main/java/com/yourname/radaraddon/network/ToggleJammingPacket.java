package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.ESMBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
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
        ctx.get().enqueueWork(() -> {
            var sender = ctx.get().getSender();
            if (sender == null) return;
            var level = sender.level();
            if (level == null || level.isClientSide) return;
            boolean near = NetworkGuards.allowSensorC2S(sender, pkt.pos);
            if (!SensorC2SGate.allow(near, near)) return;
            BlockEntity be = level.getBlockEntity(pkt.pos);
            if (be instanceof ESMBlockEntity esm) {
                if (pkt.start) esm.startJamming();
                else esm.stopJammingManual();
            }
        });
        ctx.get().setPacketHandled(true);
    }
}