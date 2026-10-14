package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.SearchRadarBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class SetScanAnglePacket {
    public final BlockPos pos;
    public final float angle;

    public SetScanAnglePacket(BlockPos pos, float angle) {
        this.pos = pos;
        this.angle = angle;
    }

    public static void encode(SetScanAnglePacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.pos);
        buf.writeFloat(pkt.angle);
    }

    public static SetScanAnglePacket decode(FriendlyByteBuf buf) {
        return new SetScanAnglePacket(buf.readBlockPos(), buf.readFloat());
    }

    public static void handle(SetScanAnglePacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            var sender = ctx.get().getSender();
            if (sender == null) return;
            var level = sender.level();
            if (level == null || level.isClientSide) return;
            if (!NetworkGuards.isFinite(pkt.angle)) return;
            if (!NetworkGuards.allowSensorC2S(sender, pkt.pos)) return;
            BlockEntity be = level.getBlockEntity(pkt.pos);
            if (be instanceof SearchRadarBlockEntity sr) {
                sr.setManualScanAngle(pkt.angle);
            }
        });
        ctx.get().setPacketHandled(true);
    }
}