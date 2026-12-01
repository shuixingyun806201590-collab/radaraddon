package com.yourname.radaraddon.crew;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;
import java.util.function.Supplier;

public record CrewWeaponTargetStatePacket(long ship,long epoch,CrewWeaponTarget target) {
    public static void encode(CrewWeaponTargetStatePacket p,FriendlyByteBuf b) { b.writeLong(p.ship);b.writeLong(p.epoch);b.writeBoolean(p.target.supported());CrewWeaponTargetPacket.writePoint(b,p.target.point());b.writeBoolean(p.target.locked()); }
    public static CrewWeaponTargetStatePacket decode(FriendlyByteBuf b) { return new CrewWeaponTargetStatePacket(b.readLong(),b.readLong(),new CrewWeaponTarget(b.readBoolean(),CrewWeaponTargetPacket.readPoint(b),b.readBoolean())); }
    public static void handle(CrewWeaponTargetStatePacket p,Supplier<NetworkEvent.Context> ctx) {
        var c=ctx.get();c.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->com.yourname.radaraddon.crew.client.CrewWeaponTargetScreen.receive(p)));c.setPacketHandled(true);
    }
}
