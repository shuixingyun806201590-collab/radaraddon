package com.yourname.radaraddon.parachute;

import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.PacketDistributor;

/** Visual samples only. No chunk tickets or client-side physics beyond vanilla tracking. */
public record RetroViewPacket(ResourceLocation dimension,int id,Vec3 at,int color,int age,int cutTicks,float ground) {
    public static final int RANGE_SQ=2000*2000;
    static void broadcast(RetroCanopyEntity e) {
        var sample=new RetroViewPacket(e.level().dimension().location(),e.getId(),e.position(),e.color(),
                (int)e.deployTicks(0),e.state()==RetroCanopyEntity.CUT?e.stateAge():-1,e.groundY());
        ParachuteNetwork.CHANNEL.send(PacketDistributor.NEAR.with(() -> new PacketDistributor.TargetPoint(
                e.getX(),e.getY(),e.getZ(),2000,e.level().dimension())), sample);
    }
    static void encode(RetroViewPacket p,FriendlyByteBuf b) {
        b.writeResourceLocation(p.dimension).writeVarInt(p.id);
        b.writeDouble(p.at.x).writeDouble(p.at.y).writeDouble(p.at.z);
        b.writeInt(p.color);
        b.writeVarInt(p.age).writeByte(p.cutTicks).writeFloat(p.ground);
    }
    static RetroViewPacket decode(FriendlyByteBuf b) {
        return new RetroViewPacket(b.readResourceLocation(),b.readVarInt(),new Vec3(b.readDouble(),b.readDouble(),b.readDouble()),
                b.readInt(),b.readVarInt(),b.readByte(),b.readFloat());
    }
    static void handle(RetroViewPacket p,Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> com.yourname.radaraddon.client.RetroView.accept(p));
        ctx.get().setPacketHandled(true);
    }
}
