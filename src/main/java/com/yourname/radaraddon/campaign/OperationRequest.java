package com.yourname.radaraddon.campaign;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;
import java.util.function.Supplier;

public record OperationRequest(BlockPos hall,int action,long atlas,long plan,int id,int[] points,String text) {
    public static final int READ=0,CREATE=1,CANCEL=2,TAKE=3,UNDO=4,ERASE=5,INK=6,ARROW=7,RING=8,BOX=9,LABEL=10,STAMP=11,EXECUTE=12,BEACH=14;
    static void encode(OperationRequest p,FriendlyByteBuf b) {
        b.writeBlockPos(p.hall); b.writeByte(p.action); b.writeLong(p.atlas); b.writeLong(p.plan);
        b.writeInt(p.id); b.writeVarIntArray(p.points); b.writeUtf(p.text,48);
    }
    static OperationRequest decode(FriendlyByteBuf b) {
        return new OperationRequest(b.readBlockPos(),b.readUnsignedByte(),b.readLong(),b.readLong(),
                b.readInt(),b.readVarIntArray(192),b.readUtf(48));
    }
    static void handle(OperationRequest p,Supplier<NetworkEvent.Context> s) {
        var c=s.get(); var player=c.getSender();
        if(player!=null) c.enqueueWork(()->OperationBoard.handle(player,p));
        c.setPacketHandled(true);
    }
}
