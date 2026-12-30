package com.yourname.radaraddon.testflight.craft;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;
import java.util.function.Supplier;

/** A button edge carries just the ridden id and four physical levels. */
public record SeatWireInput(int target,int down,SeatWireLayout edit) {
    static void encode(SeatWireInput p,FriendlyByteBuf buf) {
        buf.writeInt(p.target);
        if (p.target==SeatWireFrame.EDIT) {
            buf.writeBoolean(p.edit!=null);
            if (p.edit!=null) p.edit.write(buf);
        } else buf.writeByte(p.down);
    }

    static SeatWireInput decode(FriendlyByteBuf buf) {
        int target=buf.readInt();
        if (target==SeatWireFrame.EDIT)
            return new SeatWireInput(target,0,buf.readBoolean() ? SeatWireLayout.read(buf) : null);
        return new SeatWireInput(target,buf.readUnsignedByte(),null);
    }

    static void handle(SeatWireInput p,Supplier<NetworkEvent.Context> source) {
        var ctx=source.get();
        var player=ctx.getSender();
        if (player!=null) ctx.enqueueWork(()->SeatWireServer.receive(player,p));
        ctx.setPacketHandled(true);
    }
}
