package com.yourname.radaraddon.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * C2S（扩展通道，协议 5 起）：坐在转台结构座椅上的炮手 —— 开火 / 接管 / 释放（OrdinanceTelGunner）。
 * 不带坐标：服务端只认发送者当前骑乘的结构。
 */
public final class TelGunnerActionPacket {
    public final int action;

    public TelGunnerActionPacket(int action) {
        this.action = action;
    }

    public static void encode(TelGunnerActionPacket p, FriendlyByteBuf buf) {
        buf.writeByte(p.action);
    }

    public static TelGunnerActionPacket decode(FriendlyByteBuf buf) {
        return new TelGunnerActionPacket(buf.readUnsignedByte());
    }

    public static void handle(TelGunnerActionPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer sender = ctx.get().getSender();
            if (sender == null) return;
            com.yourname.radaraddon.ordnance.OrdinanceTelGunner.action(sender, pkt.action);
        });
        ctx.get().setPacketHandled(true);
    }
}
