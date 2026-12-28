package com.yourname.radaraddon.ai.tac;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;
import java.util.UUID;
import java.util.function.Supplier;

public record HeliRequest(int action,long[] sorties,long target,UUID soldier,int x,int z) {
    public static final int READ=0, FREE=1, HOLD=2, SUPPLY=3, FOCUS=4, MOVE=5;
    static void encode(HeliRequest p,FriendlyByteBuf b){
        b.writeByte(p.action);b.writeLongArray(p.sorties);b.writeLong(p.target);
        b.writeBoolean(p.soldier!=null);
        if(p.soldier!=null)b.writeUUID(p.soldier);
        b.writeInt(p.x);b.writeInt(p.z);
    }
    static HeliRequest decode(FriendlyByteBuf b){
        int action=b.readUnsignedByte(),n=b.readVarInt();
        if(n<0 || n>16)throw new IllegalArgumentException("Invalid helicopter selection");
        long[] ids=new long[n];
        for(int i=0;i<n;i++)ids[i]=b.readLong();
        return new HeliRequest(action,ids,b.readLong(),b.readBoolean()?b.readUUID():null,b.readInt(),b.readInt());
    }
    static void handle(HeliRequest q,Supplier<NetworkEvent.Context> supplier){
        var c=supplier.get();var player=c.getSender();
        if(player!=null)c.enqueueWork(()->HeliNet.handle(player,q));
        c.setPacketHandled(true);
    }
}
