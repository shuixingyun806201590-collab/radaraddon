package com.yourname.radaraddon.network;

import com.yourname.radaraddon.arena.ArenaMatchHud;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class ArenaMatchHudPacket {
    public final ArenaMatchHud hud;

    public ArenaMatchHudPacket(ArenaMatchHud hud) {
        this.hud = hud;
    }

    public static void encode(ArenaMatchHudPacket pkt, FriendlyByteBuf buf) {
        pkt.hud.write(buf);
    }

    public static ArenaMatchHudPacket decode(FriendlyByteBuf buf) {
        return new ArenaMatchHudPacket(ArenaMatchHud.read(buf));
    }

    public static void handle(ArenaMatchHudPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> ClientGuiDispatch.call("arenaMatchHud", ArenaMatchHudPacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}
