package com.yourname.radaraddon.network;

import com.yourname.radaraddon.DataLinkRegistry;
import com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkEvent;

import java.util.List;
import java.util.function.Supplier;

/** 火控雷达：在可用数据链频道间循环切换。 */
public class CycleDataLinkPacket {
    public final BlockPos pos;

    public CycleDataLinkPacket(BlockPos pos) {
        this.pos = pos;
    }

    public static void encode(CycleDataLinkPacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.pos);
    }

    public static CycleDataLinkPacket decode(FriendlyByteBuf buf) {
        return new CycleDataLinkPacket(buf.readBlockPos());
    }

    public static void handle(CycleDataLinkPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            var sender = ctx.get().getSender();
            if (sender == null) return;
            if (!(sender.level() instanceof ServerLevel level)) return;
            if (!NetworkGuards.requireNearBlock(sender, pkt.pos, NetworkGuards.DEFAULT_BLOCK_RANGE)) return;
            BlockEntity be = level.getBlockEntity(pkt.pos);
            if (!(be instanceof TrackingRadarBlockEntity radar)) return;

            List<DataLinkRegistry.ChannelInfo> channels = DataLinkRegistry.findAvailableChannels(level, pkt.pos, -1);
            if (channels.isEmpty()) {
                radar.setManualChannel("__AUTO__");
                return;
            }

            String current = radar.getManualShortName();
            if (current == null || current.isEmpty()) {
                current = DataLinkRegistry.displayName(level, radar.getLinkedChannel());
            }
            int idx = -1;
            for (int i = 0; i < channels.size(); i++) {
                if (channels.get(i).callsign().equalsIgnoreCase(current)
                        || channels.get(i).channel().equals(radar.getLinkedChannel())) {
                    idx = i;
                    break;
                }
            }
            int next = (idx + 1) % channels.size();
            radar.setManualChannel(channels.get(next).callsign(), sender.hasPermissions(2));
        });
        ctx.get().setPacketHandled(true);
    }
}
