package com.yourname.radaraddon.observer.net;

import io.netty.handler.codec.DecoderException;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

/** Actual server-selected subscription centre for a paced spectator. */
public record ObserverAnchorPacket(long selectedId,int followId,double x,double y,double z,boolean paced,boolean limited) {
    public ObserverAnchorPacket {
        if (selectedId<=0 || followId<0 || (limited&&!paced) || !(Math.abs(x)<29_999_000) || !(Math.abs(z)<29_999_000)
                || !Double.isFinite(y) || Math.abs(y)>30_000_000)
            throw new IllegalArgumentException("invalid spectator anchor");
    }
    public static void encode(ObserverAnchorPacket p,FriendlyByteBuf b) {
        b.writeLong(p.selectedId);b.writeVarInt(p.followId);b.writeDouble(p.x);b.writeDouble(p.y);b.writeDouble(p.z);b.writeBoolean(p.paced);b.writeBoolean(p.limited);
    }
    public static ObserverAnchorPacket decode(FriendlyByteBuf b) {
        try {
            var p=new ObserverAnchorPacket(b.readLong(),b.readVarInt(),b.readDouble(),b.readDouble(),b.readDouble(),b.readBoolean(),b.readBoolean());
            if(b.readableBytes()!=0)throw new DecoderException("trailing spectator anchor data");
            return p;
        } catch(IllegalArgumentException|IndexOutOfBoundsException failure) {
            throw new DecoderException("invalid spectator anchor",failure);
        }
    }
    public static void handle(ObserverAnchorPacket p,Supplier<NetworkEvent.Context> context) {
        var ctx=context.get();var connection=ctx.getNetworkManager();
        ctx.enqueueWork(()->ObserverClientBridge.acceptAnchor(connection,p));ctx.setPacketHandled(true);
    }
}
