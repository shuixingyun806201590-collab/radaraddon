package com.yourname.radaraddon.crew;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;
import java.util.function.Supplier;

public record CrewWeaponProfileStatePacket(long ship,long epoch,CrewWeaponProfile profile) {
    public static void encode(CrewWeaponProfileStatePacket p,FriendlyByteBuf b) { b.writeLong(p.ship);b.writeLong(p.epoch);b.writeByte(p.profile.supported());b.writeByte(p.profile.selected()); }
    public static CrewWeaponProfileStatePacket decode(FriendlyByteBuf b) { return new CrewWeaponProfileStatePacket(b.readLong(),b.readLong(),new CrewWeaponProfile(b.readUnsignedByte(),b.readByte())); }
    public static void handle(CrewWeaponProfileStatePacket p,Supplier<NetworkEvent.Context> ctx) {
        var c=ctx.get();c.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->com.yourname.radaraddon.crew.client.CrewWeaponProfileScreen.receive(p)));c.setPacketHandled(true);
    }
}
