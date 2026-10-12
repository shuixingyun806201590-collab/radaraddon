package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.AIMissileBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class AIMissileSelectPacket {
    public final BlockPos pos;
    public final int mode;

    public AIMissileSelectPacket(BlockPos pos, int mode) {
        this.pos = pos;
        this.mode = mode;
    }

    public static void encode(AIMissileSelectPacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.pos);
        buf.writeInt(pkt.mode);
    }

    public static AIMissileSelectPacket decode(FriendlyByteBuf buf) {
        return new AIMissileSelectPacket(buf.readBlockPos(), buf.readInt());
    }

    public static void handle(AIMissileSelectPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            var sender = ctx.get().getSender();
            if (sender == null) return;
            var level = sender.level();
            if (level == null || level.isClientSide) return;
            if (!NetworkGuards.requireNearBlock(sender, pkt.pos)) return;
            BlockEntity be = level.getBlockEntity(pkt.pos);
            if (be instanceof AIMissileBlockEntity ai) {
                ai.setMissileMode(pkt.mode);
            }
        });
        ctx.get().setPacketHandled(true);
    }
}