package com.yourname.radaraddon.testflight.craft;

import com.yourname.radaraddon.network.SafeClientDispatch;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;
import java.util.function.Supplier;

/** Positive destinations are the actual ridden entity id. Edits have no client-selected block position. */
public record SeatWireFrame(int target, int signals, SeatWireLayout layout) {
    public static final int EDIT=-1, LAMPS=-2, END=0;

    static void encode(SeatWireFrame p,FriendlyByteBuf buf) {
        buf.writeInt(p.target).writeByte(p.signals);
        if (p.target==EDIT || p.target>0) p.layout.write(buf);
    }

    static SeatWireFrame decode(FriendlyByteBuf buf) {
        int target=buf.readInt(), signals=buf.readUnsignedByte();
        return new SeatWireFrame(target,signals,target==EDIT || target>0 ? SeatWireLayout.read(buf) : null);
    }

    static void handle(SeatWireFrame p,Supplier<NetworkEvent.Context> source) {
        var ctx=source.get();
        ctx.enqueueWork(()->SafeClientDispatch.run("com.yourname.radaraddon.testflight.craft.client.SeatWireClient",
                "receive",SeatWireFrame.class,p));
        ctx.setPacketHandled(true);
    }
}
