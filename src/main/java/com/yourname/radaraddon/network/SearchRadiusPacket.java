package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.SearchRadarBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class SearchRadiusPacket {

    private final BlockPos pos;
    private final int radius;

    public SearchRadiusPacket(BlockPos pos, int radius) {
        this.pos = pos;
        this.radius = radius;
    }

    public static void encode(SearchRadiusPacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.pos);
        buf.writeInt(pkt.radius);
    }

    public static SearchRadiusPacket decode(FriendlyByteBuf buf) {
        return new SearchRadiusPacket(buf.readBlockPos(), buf.readInt());
    }

    public static void handle(SearchRadiusPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            var sender = ctx.get().getSender();
            if (sender == null || pkt.radius < 0 || pkt.radius > 500_000) return;
            if (!NetworkGuards.allowSensorC2S(sender, pkt.pos)) return;
            BlockEntity be = com.yourname.radaraddon.world.ExistingBlockEntities.sensorAt(
                    sender.serverLevel(), pkt.pos);
            if (be instanceof SearchRadarBlockEntity radar) {
                radar.setSearchRadius(pkt.radius);
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
