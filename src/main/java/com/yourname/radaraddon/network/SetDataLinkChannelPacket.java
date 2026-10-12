package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class SetDataLinkChannelPacket {
    public final BlockPos pos;
    public final String shortName;

    public SetDataLinkChannelPacket(BlockPos pos, String shortName) {
        this.pos = pos;
        this.shortName = shortName;
    }

    public static void encode(SetDataLinkChannelPacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.pos);
        buf.writeUtf(pkt.shortName);
    }

    public static SetDataLinkChannelPacket decode(FriendlyByteBuf buf) {
        try {
            if (buf.readableBytes() < 8) return discarded();
            BlockPos pos = buf.readBlockPos();
            if (!PacketUtf.fits(buf, 32)) return discarded();
            return new SetDataLinkChannelPacket(pos, buf.readUtf());
        } catch (Throwable ignored) {
            return discarded();
        }
    }

    private static SetDataLinkChannelPacket discarded() {
        return new SetDataLinkChannelPacket(null, "");
    }

    public static void handle(SetDataLinkChannelPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            var sender = ctx.get().getSender();
            if (sender == null || pkt.pos == null) return;
            var level = sender.level();
            if (level == null || level.isClientSide) return;
            if (!NetworkGuards.requireNearBlock(sender, pkt.pos, NetworkGuards.DEFAULT_BLOCK_RANGE)) return;
            BlockEntity be = level.getBlockEntity(pkt.pos);
            if (be instanceof TrackingRadarBlockEntity radar) {
                String name = pkt.shortName == null ? "" : pkt.shortName.trim();
                if (name.isEmpty()) name = "__AUTO__";
                radar.setManualChannel(name, sender.hasPermissions(2));
            }
        });
        ctx.get().setPacketHandled(true);
    }
}