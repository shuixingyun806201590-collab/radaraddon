package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.AIMissileBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class ToggleDumbModePacket {
    public final BlockPos pos;
    public final boolean dumbMode;

    public ToggleDumbModePacket(BlockPos pos, boolean dumbMode) {
        this.pos = pos;
        this.dumbMode = dumbMode;
    }

    public static void encode(ToggleDumbModePacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.pos);
        buf.writeBoolean(pkt.dumbMode);
    }

    public static ToggleDumbModePacket decode(FriendlyByteBuf buf) {
        return new ToggleDumbModePacket(buf.readBlockPos(), buf.readBoolean());
    }

    public static void handle(ToggleDumbModePacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            var sender = ctx.get().getSender();
            if (sender == null) return;
            var level = sender.level();
            if (level == null || level.isClientSide) return;
            if (!NetworkGuards.requireNearBlock(sender, pkt.pos)) return;
            BlockEntity be = level.getBlockEntity(pkt.pos);
            if (be instanceof AIMissileBlockEntity launcher) {
                launcher.setDumbMode(pkt.dumbMode);
            }
        });
        ctx.get().setPacketHandled(true);
    }
}