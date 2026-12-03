package com.yourname.radaraddon.weather.net;

import com.yourname.radaraddon.weather.WeatherImpulse;
import com.yourname.radaraddon.weather.WeatherTimeline;
import com.yourname.radaraddon.network.SafeClientDispatch;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkEvent;
import java.util.function.Supplier;

/** Complete bounded snapshot also repairs late join, dimension changes and missed visual events. */
public record WeatherSnapshotPacket(ResourceLocation dimension,long serverTick,boolean regional,WeatherImpulse[] impulses) {
    public WeatherSnapshotPacket(ResourceLocation dimension,long tick,WeatherImpulse[] impulses){this(dimension,tick,true,impulses);}
    public WeatherSnapshotPacket {
        if(dimension==null || impulses.length>WeatherTimeline.LIMIT)throw new IllegalArgumentException("Weather snapshot size");
        long previous=0;
        for(WeatherImpulse impulse:impulses){
            if(impulse==null || !impulse.alive(serverTick) || impulse.id()<=previous)
                throw new IllegalArgumentException("Weather snapshot age/order");
            previous=impulse.id();
        }
        impulses=impulses.clone();
    }
    @Override public WeatherImpulse[] impulses(){return impulses.clone();}
    public static void encode(WeatherSnapshotPacket p,FriendlyByteBuf b){
        b.writeResourceLocation(p.dimension);b.writeLong(p.serverTick);b.writeBoolean(p.regional);b.writeByte(p.impulses.length);
        for(WeatherImpulse i:p.impulses){b.writeLong(i.id());b.writeLong(i.born());b.writeDouble(i.x());
            b.writeDouble(i.y());b.writeDouble(i.z());b.writeFloat(i.radius());b.writeFloat(i.strength());}
    }
    public static WeatherSnapshotPacket decode(FriendlyByteBuf b){
        var dimension=b.readResourceLocation();long tick=b.readLong();boolean regional=b.readBoolean();int count=b.readUnsignedByte();
        if(count>WeatherTimeline.LIMIT)throw new IllegalArgumentException("Weather snapshot size");
        WeatherImpulse[] impulses=new WeatherImpulse[count];
        for(int i=0;i<count;i++)impulses[i]=new WeatherImpulse(b.readLong(),b.readLong(),b.readDouble(),
                b.readDouble(),b.readDouble(),b.readFloat(),b.readFloat());
        return new WeatherSnapshotPacket(dimension,tick,regional,impulses);
    }
    public static void handle(WeatherSnapshotPacket packet,Supplier<NetworkEvent.Context> context){
        context.get().enqueueWork(()->SafeClientDispatch.run(
                "com.yourname.radaraddon.weather.client.WeatherClientState","receive",WeatherSnapshotPacket.class,packet));
        context.get().setPacketHandled(true);
    }
}
