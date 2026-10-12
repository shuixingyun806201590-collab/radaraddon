package com.yourname.radaraddon.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** S2C：战术俯视内的操作反馈（聊天框在 RTS 下不可见） */
public class CarrierTacticalToastPacket {

    public final String message;

    public CarrierTacticalToastPacket(String message) {
        this.message = message == null ? "" : message;
    }

    public static void encode(CarrierTacticalToastPacket pkt, FriendlyByteBuf buf) {
        buf.writeUtf(pkt.message, 512);
    }

    public static CarrierTacticalToastPacket decode(FriendlyByteBuf buf) {
        return new CarrierTacticalToastPacket(buf.readUtf(512));
    }

    public static void handle(CarrierTacticalToastPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("carrierTacticalToast", CarrierTacticalToastPacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}
