package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import com.yourname.radaraddon.block.entity.SearchRadarBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 搜索 / 机载雷达设置数据链呼号。 */
public class SetDataLinkCallsignPacket {
    public final BlockPos pos;
    public final String callsign;

    public SetDataLinkCallsignPacket(BlockPos pos, String callsign) {
        this.pos = pos;
        this.callsign = callsign == null ? "" : callsign;
    }

    public static void encode(SetDataLinkCallsignPacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.pos);
        buf.writeUtf(pkt.callsign, 16);
    }

    public static SetDataLinkCallsignPacket decode(FriendlyByteBuf buf) {
        return new SetDataLinkCallsignPacket(buf.readBlockPos(), buf.readUtf(16));
    }

    public static void handle(SetDataLinkCallsignPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            var sender = ctx.get().getSender();
            if (sender == null) return;
            if (!NetworkGuards.requireNearBlock(sender, pkt.pos, NetworkGuards.DEFAULT_BLOCK_RANGE)) return;
            BlockEntity be = sender.level().getBlockEntity(pkt.pos);
            if (be instanceof SearchRadarBlockEntity search) {
                search.setCallsign(pkt.callsign);
            } else if (be instanceof AirborneRadarBlockEntity air) {
                air.setCallsign(pkt.callsign);
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
