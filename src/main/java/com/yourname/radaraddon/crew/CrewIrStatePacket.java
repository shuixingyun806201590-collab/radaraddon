package com.yourname.radaraddon.crew;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;
import java.util.function.Supplier;

/** Measured head axis/status only. No hidden target identity is sent to the crew HUD. */
public record CrewIrStatePacket(long ship,long epoch,boolean enabled,int code,float signal,Vec3 origin,Vec3 axis) {
    public static void encode(CrewIrStatePacket p,FriendlyByteBuf b) {
        b.writeLong(p.ship);b.writeLong(p.epoch);b.writeBoolean(p.enabled);b.writeVarInt(p.code);b.writeFloat(p.signal);
        b.writeBoolean(p.origin!=null&&p.axis!=null);
        if(p.origin!=null&&p.axis!=null) { b.writeDouble(p.origin.x);b.writeDouble(p.origin.y);b.writeDouble(p.origin.z);b.writeDouble(p.axis.x);b.writeDouble(p.axis.y);b.writeDouble(p.axis.z); }
    }
    public static CrewIrStatePacket decode(FriendlyByteBuf b) {
        long ship=b.readLong(),epoch=b.readLong();boolean on=b.readBoolean();int code=b.readVarInt();float signal=b.readFloat();
        Vec3 origin=null,axis=null;if(b.readBoolean()) { origin=new Vec3(b.readDouble(),b.readDouble(),b.readDouble());axis=new Vec3(b.readDouble(),b.readDouble(),b.readDouble()); }
        return new CrewIrStatePacket(ship,epoch,on,code,signal,origin,axis);
    }
    public static void handle(CrewIrStatePacket p,Supplier<NetworkEvent.Context> context) {
        context.get().enqueueWork(()->com.yourname.radaraddon.network.SafeClientDispatch.run("com.yourname.radaraddon.crew.client.CrewIrClient","receive",CrewIrStatePacket.class,p));context.get().setPacketHandled(true);
    }
}
