package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.ESMBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class ToggleChaffPacket {
    public final BlockPos pos;
    public final boolean start;

    public ToggleChaffPacket(BlockPos pos, boolean start) {
        this.pos = pos;
        this.start = start;
    }

    public static void encode(ToggleChaffPacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.pos);
        buf.writeBoolean(pkt.start);
    }

    public static ToggleChaffPacket decode(FriendlyByteBuf buf) {
        return new ToggleChaffPacket(buf.readBlockPos(), buf.readBoolean());
    }

    public static void handle(ToggleChaffPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            var sender = ctx.get().getSender();
            if (sender == null) return;
            var level = sender.level();
            if (level == null || level.isClientSide) return;
            if (!NetworkGuards.allowSensorC2S(sender, pkt.pos)) return;
            BlockEntity be = level.getBlockEntity(pkt.pos);
            if (be instanceof ESMBlockEntity esm) {
                if (pkt.start) esm.startChaff();
                else esm.stopChaff();
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
