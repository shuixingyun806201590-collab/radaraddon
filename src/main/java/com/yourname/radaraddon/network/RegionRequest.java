package com.yourname.radaraddon.network;

import com.yourname.radaraddon.campaign.RegionControl;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

public record RegionRequest(int source,BlockPos station,UUID screen,String action,int x,int z,
                            UUID id,long version,String arg) {
    public static final int RADIO=0,HALL=1,HAND=2,CABIN=3;
    public static final UUID NEW=new UUID(0,0);

    static void encode(RegionRequest p,FriendlyByteBuf b) {
        b.writeByte(p.source); b.writeBlockPos(p.station); b.writeUUID(p.screen);
        b.writeUtf(p.action,16); b.writeInt(p.x); b.writeInt(p.z);
        b.writeUUID(p.id); b.writeLong(p.version); b.writeUtf(p.arg,520);
    }
    static RegionRequest decode(FriendlyByteBuf b) {
        return new RegionRequest(b.readUnsignedByte(),b.readBlockPos(),b.readUUID(),b.readUtf(16),
            b.readInt(),b.readInt(),b.readUUID(),b.readLong(),b.readUtf(520));
    }
    static void handle(RegionRequest p,Supplier<NetworkEvent.Context> ctx) {
        var c=ctx.get();
        var player=c.getSender();
        if(player!=null)c.enqueueWork(()->RegionControl.receive(player,p));
        c.setPacketHandled(true);
    }
}
