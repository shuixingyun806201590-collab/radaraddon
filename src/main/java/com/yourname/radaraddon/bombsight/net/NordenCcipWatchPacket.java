package com.yourname.radaraddon.bombsight.net;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * C2S (bombsight protocol 3, CCIP-1): the pilot's HUD shows a CCIP for the rack its fire key would release next (radar = the
 * airborne radar / FCR the HUD belongs to). Sent every 500 ms while wanted; on = false stops it at once. The server answers
 * with {@link NordenCcipPacket} every 2 ticks until 40 ticks pass without a refresh. Top-level class.
 */
public final class NordenCcipWatchPacket {
    public final BlockPos radar, rack;
    public final boolean on;

    public NordenCcipWatchPacket(BlockPos radar, BlockPos rack, boolean on) { this.radar = radar; this.rack = rack; this.on = on; }

    public static void encode(NordenCcipWatchPacket p, FriendlyByteBuf b) { b.writeBlockPos(p.radar); b.writeBlockPos(p.rack); b.writeBoolean(p.on); }

    public static NordenCcipWatchPacket decode(FriendlyByteBuf b) { return new NordenCcipWatchPacket(b.readBlockPos(), b.readBlockPos(), b.readBoolean()); }

    public static void handle(NordenCcipWatchPacket p, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer sp = ctx.get().getSender();
        ctx.get().enqueueWork(() -> { if (sp != null) com.yourname.radaraddon.bombsight.NordenCcipService.onWatch(sp, p); });
        ctx.get().setPacketHandled(true);
    }
}
