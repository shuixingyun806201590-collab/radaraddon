package com.yourname.radaraddon.crew;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;
import java.util.*;
import java.util.function.Supplier;

/** Passive receiver picture; bounded display count does not cap the number of emitters that can be selected. */
public record CrewArmStatePacket(long ship,long epoch,boolean open,int state,int selectedKind,Vec3 origin,Vec3 axis,Vec3 selected,List<CrewArmBearing> contacts) {
    public static final int MAX_SHOWN=8;
    public CrewArmStatePacket { contacts=List.copyOf(contacts);if(contacts.size()>MAX_SHOWN)throw new IllegalArgumentException("ARM picture size"); }
    private static void vector(FriendlyByteBuf b,Vec3 v) { b.writeBoolean(v!=null);if(v!=null){b.writeDouble(v.x);b.writeDouble(v.y);b.writeDouble(v.z);} }
    private static Vec3 vector(FriendlyByteBuf b) { return b.readBoolean()?new Vec3(b.readDouble(),b.readDouble(),b.readDouble()):null; }
    public static void encode(CrewArmStatePacket p,FriendlyByteBuf b) {
        b.writeLong(p.ship);b.writeLong(p.epoch);b.writeBoolean(p.open);b.writeVarInt(p.state);b.writeVarInt(p.selectedKind);
        vector(b,p.origin);vector(b,p.axis);vector(b,p.selected);b.writeVarInt(p.contacts.size());
        for(var c:p.contacts){vector(b,c.direction());b.writeVarInt(c.kind());}
    }
    public static CrewArmStatePacket decode(FriendlyByteBuf b) {
        long ship=b.readLong(),epoch=b.readLong();boolean open=b.readBoolean();int state=b.readVarInt(),kind=b.readVarInt();
        Vec3 origin=vector(b),axis=vector(b),selected=vector(b);int count=b.readVarInt();if(count<0||count>MAX_SHOWN)throw new IllegalArgumentException("ARM picture size");
        var contacts=new ArrayList<CrewArmBearing>();for(int i=0;i<count;i++)contacts.add(new CrewArmBearing(vector(b),b.readVarInt()));
        return new CrewArmStatePacket(ship,epoch,open,state,kind,origin,axis,selected,contacts);
    }
    public static void handle(CrewArmStatePacket p,Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(()->com.yourname.radaraddon.network.SafeClientDispatch.run("com.yourname.radaraddon.crew.client.CrewArmClient","receive",CrewArmStatePacket.class,p));ctx.get().setPacketHandled(true);
    }
}
