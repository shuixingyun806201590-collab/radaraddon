package com.yourname.radaraddon.array;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;
import java.util.function.Supplier;

public record ArraySyncPacket(ResourceLocation dimension,BlockPos pos,ArrayPose pose,boolean deployed) {
    public static void encode(ArraySyncPacket p,FriendlyByteBuf b){b.writeResourceLocation(p.dimension);b.writeBlockPos(p.pos);ArrayData.write(b,p.pose);b.writeBoolean(p.deployed);}
    public static ArraySyncPacket decode(FriendlyByteBuf b){return new ArraySyncPacket(b.readResourceLocation(),b.readBlockPos(),ArrayData.read(b),b.readBoolean());}
    public static void handle(ArraySyncPacket p,Supplier<NetworkEvent.Context> ctx){
        ctx.get().enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->ArrayClient.sync(p)));ctx.get().setPacketHandled(true);
    }
}
