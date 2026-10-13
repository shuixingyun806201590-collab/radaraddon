package com.yourname.radaraddon.eo.net;

import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;
import com.yourname.radaraddon.network.SafeClientDispatch;

/** Presentation only for clients already observing the loaded device chunk; grants no control. */
public record EoPosePacket(ResourceLocation dimension,BlockPos pos,long tick,float yaw,float pitch,float zoom,
                           Vec3 aim,double range,long ship,boolean laser) {
    public static void encode(EoPosePacket p,FriendlyByteBuf b){
        b.writeResourceLocation(p.dimension);b.writeBlockPos(p.pos);b.writeLong(p.tick);
        b.writeFloat(p.yaw);b.writeFloat(p.pitch);b.writeFloat(p.zoom);
        b.writeDouble(p.aim.x);b.writeDouble(p.aim.y);b.writeDouble(p.aim.z);b.writeDouble(p.range);b.writeLong(p.ship);b.writeBoolean(p.laser);
    }
    public static EoPosePacket decode(FriendlyByteBuf b){
        return new EoPosePacket(b.readResourceLocation(),b.readBlockPos(),b.readLong(),b.readFloat(),b.readFloat(),b.readFloat(),
                new Vec3(b.readDouble(),b.readDouble(),b.readDouble()),b.readDouble(),b.readLong(),b.readBoolean());
    }
    public static void handle(EoPosePacket p,Supplier<NetworkEvent.Context> ctx){
        ctx.get().enqueueWork(()->SafeClientDispatch.run("com.yourname.radaraddon.client.eo.EoDeviceViews","receive",EoPosePacket.class,p));
        ctx.get().setPacketHandled(true);
    }
}
