package com.yourname.radaraddon.array;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkEvent;
import java.util.function.Supplier;

public record ArrayEditPacket(ResourceLocation dimension,BlockPos pos,ArrayPose pose,boolean deployed) {
    public static void encode(ArrayEditPacket p,FriendlyByteBuf b){b.writeResourceLocation(p.dimension);b.writeBlockPos(p.pos);ArrayData.write(b,p.pose);b.writeBoolean(p.deployed);}
    public static ArrayEditPacket decode(FriendlyByteBuf b){return new ArrayEditPacket(b.readResourceLocation(),b.readBlockPos(),ArrayData.read(b),b.readBoolean());}
    public static void handle(ArrayEditPacket p,Supplier<NetworkEvent.Context> ctx){
        ctx.get().enqueueWork(()->{
            var player=ctx.get().getSender();
            if(player==null||!player.level().dimension().location().equals(p.dimension)||!p.pose.valid()||!ArrayNetwork.mayEdit(player,p.pos))return;
            if(player.level().getBlockEntity(p.pos) instanceof ArrayPart part)part.configure(p.pose,p.deployed);
        });ctx.get().setPacketHandled(true);
    }
}
