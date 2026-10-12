package com.yourname.radaraddon.network;

import com.yourname.radaraddon.radio.RadioBroadcast;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** C2S：发报（urgent=紧急报文，客户端标红） */
public class RadioSendTextPacket {
    public final String text;
    public final boolean urgent;

    public RadioSendTextPacket(String text) {
        this(text, false);
    }

    public RadioSendTextPacket(String text, boolean urgent) {
        this.text = text == null ? "" : text;
        this.urgent = urgent;
    }

    public static void encode(RadioSendTextPacket p, FriendlyByteBuf b) {
        b.writeUtf(p.text, 96);
        b.writeBoolean(p.urgent);
    }

    public static RadioSendTextPacket decode(FriendlyByteBuf b) {
        return new RadioSendTextPacket(b.readUtf(96), b.readBoolean());
    }

    public static void handle(RadioSendTextPacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer s = ctx.get().getSender();
            if (s == null) return;
            RadioBroadcast.sendText(s, p.text, p.urgent);
        });
        ctx.get().setPacketHandled(true);
    }
}
