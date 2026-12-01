package com.yourname.radaraddon.crew;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;
import java.util.function.Supplier;

/** Only an intent; the current server seat and ship determine which antennas may be switched. */
public record CrewRadarPacket(long ship) {
    public static void encode(CrewRadarPacket p, FriendlyByteBuf b) { b.writeLong(p.ship); }
    public static CrewRadarPacket decode(FriendlyByteBuf b) { return new CrewRadarPacket(b.readLong()); }
    public static void handle(CrewRadarPacket p, Supplier<NetworkEvent.Context> context) {
        var c=context.get();
        c.enqueueWork(() -> { if(c.getSender()!=null) CrewRadar.toggle(c.getSender(),p.ship); });
        c.setPacketHandled(true);
    }
}
