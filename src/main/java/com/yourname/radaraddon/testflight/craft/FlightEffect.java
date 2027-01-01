package com.yourname.radaraddon.testflight.craft;

import com.yourname.radaraddon.network.SafeClientDispatch;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.PacketDistributor;

/** Send a world-space segment, independent of entity tracking, chunk tracking and particle settings. */
public record FlightEffect(int kind,ResourceLocation dimension,Vec3 from,Vec3 to) {
    public static final int LAUNCH=0, BOOST=1, FALL=2, IMPACT=3, SEPARATE=4, SMOKE=5, CRITICAL=6;
    public static final int LIGHT_SMOKE=7;
    static final int LIGHT_SMOKE_PERIOD=4;
    static final int SMOKE_PERIOD=2;
    public static final double RANGE=5000;
    public static final float FALL_RANGE=1800, LAUNCH_RANGE=550, IMPACT_RANGE=2800;
    static double broadcastRange(int kind){
        // Keep the previous visual horizon for observers beyond the audible radius.
        return Math.max(RANGE,switch(kind){
            case FALL -> FALL_RANGE;
            case LAUNCH -> LAUNCH_RANGE;
            case IMPACT -> IMPACT_RANGE;
            default -> 0f;
        });
    }
    static void critical(net.minecraft.server.level.ServerPlayer pilot){
        if(CraftNetwork.canReceive(pilot))
            CraftNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(()->pilot),
                    new FlightEffect(CRITICAL,pilot.serverLevel().dimension().location(),Vec3.ZERO,Vec3.ZERO));
    }
    static void send(ServerLevel level,int kind,Vec3 from,Vec3 to){
        sendExcept(level,kind,from,to,null);
    }
    // The pilot emits ignition and thrust locally from the same clock as the seat.
    static void sendExcept(ServerLevel level,int kind,Vec3 from,Vec3 to,net.minecraft.server.level.ServerPlayer pilot){
        if(!Double.isFinite(from.lengthSqr()+to.lengthSqr()))return;
        var event=new FlightEffect(kind,level.dimension().location(),from,to);
        double range=broadcastRange(kind);
        for(var viewer:level.players()){
            if(viewer==pilot)continue;
            Vec3 eye=VsPhysics.viewerPosition(viewer);
            if(eye!=null && eye.distanceToSqr(to)<=range*range
                    && CraftNetwork.canReceive(viewer))
                CraftNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(()->viewer),event);
        }
    }
    static void encode(FlightEffect f,FriendlyByteBuf buf){
        buf.writeByte(f.kind);buf.writeResourceLocation(f.dimension);
        buf.writeDouble(f.from.x);buf.writeDouble(f.from.y);buf.writeDouble(f.from.z);
        buf.writeDouble(f.to.x);buf.writeDouble(f.to.y);buf.writeDouble(f.to.z);
    }
    static FlightEffect decode(FriendlyByteBuf buf){
        return new FlightEffect(buf.readUnsignedByte(),buf.readResourceLocation(),
            new Vec3(buf.readDouble(),buf.readDouble(),buf.readDouble()),
            new Vec3(buf.readDouble(),buf.readDouble(),buf.readDouble()));
    }
    static void handle(FlightEffect event,Supplier<NetworkEvent.Context> context){
        var ctx=context.get();
        ctx.enqueueWork(()->SafeClientDispatch.run("com.yourname.radaraddon.client.EscapeEffects","receive",FlightEffect.class,event));
        ctx.setPacketHandled(true);
    }
}
