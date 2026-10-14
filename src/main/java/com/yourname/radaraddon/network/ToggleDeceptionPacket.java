package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.ESMBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class ToggleDeceptionPacket {
    public final BlockPos pos;
    public final boolean start;

    public ToggleDeceptionPacket(BlockPos pos, boolean start) {
        this.pos = pos;
        this.start = start;
    }

    public static void encode(ToggleDeceptionPacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.pos);
        buf.writeBoolean(pkt.start);
    }

    public static ToggleDeceptionPacket decode(FriendlyByteBuf buf) {
        return new ToggleDeceptionPacket(buf.readBlockPos(), buf.readBoolean());
    }

    public static void handle(ToggleDeceptionPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            var sender = ctx.get().getSender();
            if (sender == null) return;
            var level = sender.level();
            if (level == null || level.isClientSide) return;
            if (!NetworkGuards.allowSensorC2S(sender, pkt.pos)) return;
            BlockEntity be = level.getBlockEntity(pkt.pos);
            if (be instanceof ESMBlockEntity esm) {
                if (pkt.start) esm.startDeception();
                else esm.stopDeceptionManual();
            }
        });
        ctx.get().setPacketHandled(true);
    }
}