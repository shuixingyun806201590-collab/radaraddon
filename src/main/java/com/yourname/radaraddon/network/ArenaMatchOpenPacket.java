package com.yourname.radaraddon.network;

import com.yourname.radaraddon.arena.ArenaMatchHud;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 打开赛中 HUD（战斗员或观战） */
public class ArenaMatchOpenPacket {
    public final ArenaMatchHud hud;

    public ArenaMatchOpenPacket(ArenaMatchHud hud) {
        this.hud = hud;
    }

    public static void encode(ArenaMatchOpenPacket pkt, FriendlyByteBuf buf) {
        pkt.hud.write(buf);
    }

    public static ArenaMatchOpenPacket decode(FriendlyByteBuf buf) {
        return new ArenaMatchOpenPacket(ArenaMatchHud.read(buf));
    }

    public static void handle(ArenaMatchOpenPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> ClientGuiDispatch.call("arenaMatchOpen", ArenaMatchOpenPacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}
