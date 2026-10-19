package com.yourname.radaraddon.array;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;
import java.util.function.Supplier;

/** Pose, deployment and the antenna's callsign/electronic steering; panels send an empty callsign. */
public record ArraySyncPacket(ResourceLocation dimension,BlockPos pos,ArrayPose pose,boolean deployed,String callsign,float cmdYaw,float cmdPitch,boolean wiggle) {
    public static final int CALLSIGN_MAX=16;
    public ArraySyncPacket(ResourceLocation dimension,BlockPos pos,ArrayPose pose,boolean deployed){this(dimension,pos,pose,deployed,"",0,0,true);}
    public static void encode(ArraySyncPacket p,FriendlyByteBuf b){b.writeResourceLocation(p.dimension);b.writeBlockPos(p.pos);ArrayData.write(b,p.pose);b.writeBoolean(p.deployed);
        b.writeUtf(p.callsign==null?"":p.callsign,CALLSIGN_MAX);b.writeFloat(p.cmdYaw);b.writeFloat(p.cmdPitch);b.writeBoolean(p.wiggle);}
    public static ArraySyncPacket decode(FriendlyByteBuf b){return new ArraySyncPacket(b.readResourceLocation(),b.readBlockPos(),ArrayData.read(b),b.readBoolean(),b.readUtf(CALLSIGN_MAX),b.readFloat(),b.readFloat(),b.readBoolean());}
    public static void handle(ArraySyncPacket p,Supplier<NetworkEvent.Context> ctx){
        ctx.get().enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->ArrayClient.sync(p)));ctx.get().setPacketHandled(true);
    }
}
