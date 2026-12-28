package com.yourname.radaraddon.network;

import com.yourname.radaraddon.logistics.RadioStock;
import com.yourname.radaraddon.radionet.MiluStrikeOps;
import com.yourname.radaraddon.radionet.RadioNetOps;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.network.NetworkEvent;
import java.util.WeakHashMap;
import java.util.function.Supplier;

/** Owner, roster, prices and availability are never supplied by the caller. */
public record RadioStockRequest(int session) {
    private static final WeakHashMap<ServerPlayer, Integer> LAST = new WeakHashMap<>();

    static void encode(RadioStockRequest request, FriendlyByteBuf b) { b.writeInt(request.session); }
    static RadioStockRequest decode(FriendlyByteBuf b) { return new RadioStockRequest(b.readInt()); }

    static void handle(RadioStockRequest request, Supplier<NetworkEvent.Context> ctx) {
        var c = ctx.get();
        ServerPlayer player = c.getSender();
        if (player != null) c.enqueueWork(() -> request.reply(player));
        c.setPacketHandled(true);
    }

    private void reply(ServerPlayer p) {
        if (!p.isAlive() || p.isSpectator() || p instanceof FakePlayer) return;
        int now = p.server.getTickCount();
        Integer last = LAST.get(p);
        if (last != null && now - last < 10) return;
        LAST.put(p, now);
        if (RadioNetOps.findNear(p) == null) return;
        int[] counts = RadioStock.counts(p);
        RadioNetChannel.sendTo(p, new RadioStockSnapshot(session,
                counts[0], counts[1], counts[2], counts[3], counts[4], counts[5], counts[6], MiluStrikeOps.activeAmmo(p)));
    }
}
