package com.yourname.radaraddon.eo.net;

import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;
import com.yourname.radaraddon.network.SafeClientDispatch;

/** Launch identity/config is sent once, separately from subsequent flight motion snapshots. */
public record EoFlightPacket(UUID missile,int mode) {
    public static void encode(EoFlightPacket p,FriendlyByteBuf b){b.writeUUID(p.missile);b.writeVarInt(p.mode);}
    public static EoFlightPacket decode(FriendlyByteBuf b){UUID id=b.readUUID();int mode=b.readVarInt();if(mode<0||mode>4)throw new IllegalArgumentException("EO head");return new EoFlightPacket(id,mode);}
    public static void handle(EoFlightPacket p,Supplier<NetworkEvent.Context> ctx){ctx.get().enqueueWork(()->
            SafeClientDispatch.run("com.yourname.radaraddon.client.eo.EoClientSession","flight",EoFlightPacket.class,p));ctx.get().setPacketHandled(true);}
}
