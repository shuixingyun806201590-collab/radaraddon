package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.MissileWarningBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class MissileWarningRadiusPacket {
    private final BlockPos pos;
    private final int radius;

    public MissileWarningRadiusPacket(BlockPos pos, int radius) {
        this.pos = pos;
        this.radius = radius;
    }

    public static void encode(MissileWarningRadiusPacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.pos);
        buf.writeInt(pkt.radius);
    }

    public static MissileWarningRadiusPacket decode(FriendlyByteBuf buf) {
        return new MissileWarningRadiusPacket(buf.readBlockPos(), buf.readInt());
    }

    public static void handle(MissileWarningRadiusPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            var sender = ctx.get().getSender();
            if (sender == null || pkt.radius < 500 || pkt.radius > 3000) return;
            if (!NetworkGuards.allowSensorC2S(sender, pkt.pos)) return;
            BlockEntity be = com.yourname.radaraddon.world.ExistingBlockEntities.sensorAt(
                    sender.serverLevel(), pkt.pos);
            if (be instanceof MissileWarningBlockEntity radar) {
                radar.setSearchRadius(pkt.radius);
            }
        });
        ctx.get().setPacketHandled(true);
    }
}