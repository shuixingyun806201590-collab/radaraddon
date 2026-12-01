package com.yourname.radaraddon.crew;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;
import java.util.function.Supplier;

/** Explicit next-round choice; server validates seat, ship, inventory and ram lock. */
public record CrewAmmoSelectPacket(long ship, int choice,long weaponEpoch) {
    public CrewAmmoSelectPacket(long ship,int choice) { this(ship,choice,0); }
    public static void encode(CrewAmmoSelectPacket p, FriendlyByteBuf b) { b.writeLong(p.ship); b.writeByte(p.choice); b.writeLong(p.weaponEpoch); }
    public static CrewAmmoSelectPacket decode(FriendlyByteBuf b) { return new CrewAmmoSelectPacket(b.readLong(), b.readUnsignedByte(),b.readLong()); }
    public static void handle(CrewAmmoSelectPacket p, Supplier<NetworkEvent.Context> ctx) {
        var c = ctx.get();
        c.enqueueWork(() -> { if (c.getSender() != null) CrewGun.selectAmmo(c.getSender(), p.ship, p.choice,p.weaponEpoch); });
        c.setPacketHandled(true);
    }
}
