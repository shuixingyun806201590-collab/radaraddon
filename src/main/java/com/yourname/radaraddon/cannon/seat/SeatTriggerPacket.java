package com.yourname.radaraddon.cannon.seat;

import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

/** The seat ID rejects input in transit during a seat change. The server resolves the ship and nose. */
record SeatTriggerPacket(int seatId, boolean triggerDown, boolean cancel) {
    static void encode(SeatTriggerPacket packet, FriendlyByteBuf buf) {
        buf.writeVarInt(packet.seatId);
        buf.writeBoolean(packet.triggerDown);
        buf.writeBoolean(packet.cancel);
    }

    static SeatTriggerPacket decode(FriendlyByteBuf buf) {
        return new SeatTriggerPacket(buf.readVarInt(), buf.readBoolean(), buf.readBoolean());
    }

    static void handle(SeatTriggerPacket packet, Supplier<NetworkEvent.Context> supplier) {
        var context = supplier.get();
        var pilot = context.getSender();
        if (pilot != null) context.enqueueWork(() -> SeatCannonControl.input(pilot, packet));
        context.setPacketHandled(true);
    }
}
