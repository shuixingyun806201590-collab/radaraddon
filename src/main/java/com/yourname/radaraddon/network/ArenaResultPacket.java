package com.yourname.radaraddon.network;

import com.yourname.radaraddon.arena.ArenaMatchResult;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 战后结算页 */
public class ArenaResultPacket {
    public final ArenaMatchResult result;

    public ArenaResultPacket(ArenaMatchResult result) {
        this.result = result;
    }

    public static void encode(ArenaResultPacket pkt, FriendlyByteBuf buf) {
        pkt.result.write(buf);
    }

    public static ArenaResultPacket decode(FriendlyByteBuf buf) {
        return new ArenaResultPacket(ArenaMatchResult.read(buf));
    }

    public static void handle(ArenaResultPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> ClientGuiDispatch.call("arenaResult", ArenaResultPacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}
