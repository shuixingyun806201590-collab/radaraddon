package com.yourname.radaraddon.crew;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;
import java.util.function.Supplier;

/** Explicit next-round choice; server validates seat, ship, inventory and ram lock. */
public record CrewAmmoSelectPacket(long ship, int choice) {
    public static void encode(CrewAmmoSelectPacket p, FriendlyByteBuf b) { b.writeLong(p.ship); b.writeByte(p.choice); }
    public static CrewAmmoSelectPacket decode(FriendlyByteBuf b) { return new CrewAmmoSelectPacket(b.readLong(), b.readUnsignedByte()); }
    public static void handle(CrewAmmoSelectPacket p, Supplier<NetworkEvent.Context> ctx) {
        var c = ctx.get();
        c.enqueueWork(() -> { if (c.getSender() != null) CrewGun.selectAmmo(c.getSender(), p.ship, p.choice); });
        c.setPacketHandled(true);
    }
}
