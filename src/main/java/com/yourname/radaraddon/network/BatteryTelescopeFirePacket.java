package com.yourname.radaraddon.network;

import com.yourname.radaraddon.cannon.BatteryTelescopeBridge;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 客户端 → 服务端：炮队镜左键齐射整链。 */
public class BatteryTelescopeFirePacket {

    public BatteryTelescopeFirePacket() {}

    public static void encode(BatteryTelescopeFirePacket p, FriendlyByteBuf buf) {}

    public static BatteryTelescopeFirePacket decode(FriendlyByteBuf buf) {
        return new BatteryTelescopeFirePacket();
    }

    public static void handle(BatteryTelescopeFirePacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer sp = ctx.get().getSender();
            if (sp == null || !(sp.level() instanceof ServerLevel sl)) return;
            BatteryTelescopeBridge.tryFireAll(sp, sl);
        });
        ctx.get().setPacketHandled(true);
    }
}
