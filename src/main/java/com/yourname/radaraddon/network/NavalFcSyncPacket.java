package com.yourname.radaraddon.network;

import com.yourname.radaraddon.navalfc.NavalFcBoard;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class NavalFcSyncPacket {
    public final NavalFcBoard board;

    public NavalFcSyncPacket(NavalFcBoard board) {
        this.board = board;
    }

    public static void encode(NavalFcSyncPacket p, FriendlyByteBuf buf) {
        p.board.encode(buf);
    }

    public static NavalFcSyncPacket decode(FriendlyByteBuf buf) {
        return new NavalFcSyncPacket(NavalFcBoard.decode(buf));
    }

    public static void handle(NavalFcSyncPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("navalFcSync", NavalFcSyncPacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}
