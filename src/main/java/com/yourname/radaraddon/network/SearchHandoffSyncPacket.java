package com.yourname.radaraddon.network;

import com.yourname.radaraddon.navalfc.NavalFcSlewBridge;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

public class SearchHandoffSyncPacket {
    public final BlockPos searchPos;
    public final List<NavalFcSlewBridge.HandoffDest> dests;

    public SearchHandoffSyncPacket(BlockPos searchPos, List<NavalFcSlewBridge.HandoffDest> dests) {
        this.searchPos = searchPos;
        this.dests = dests != null ? dests : List.of();
    }

    public static void encode(SearchHandoffSyncPacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.searchPos);
        buf.writeByte(Math.min(12, p.dests.size()));
        int n = 0;
        for (var d : p.dests) {
            if (n++ >= 12) break;
            buf.writeByte(d.kind());
            buf.writeBlockPos(d.pos());
            buf.writeUtf(d.label() == null ? "" : d.label(), 48);
        }
    }

    public static SearchHandoffSyncPacket decode(FriendlyByteBuf buf) {
        BlockPos pos = buf.readBlockPos();
        int n = buf.readUnsignedByte();
        List<NavalFcSlewBridge.HandoffDest> dests = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            byte k = buf.readByte();
            BlockPos p = buf.readBlockPos();
            String lab = buf.readUtf(48);
            dests.add(new NavalFcSlewBridge.HandoffDest(k, p, lab));
        }
        return new SearchHandoffSyncPacket(pos, dests);
    }

    public static void handle(SearchHandoffSyncPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("searchHandoffSync", SearchHandoffSyncPacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}
