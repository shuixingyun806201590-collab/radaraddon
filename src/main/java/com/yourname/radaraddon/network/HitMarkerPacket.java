package com.yourname.radaraddon.network;

import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

public record HitMarkerPacket(byte kind) {
    public static final byte HIT=0, VEHICLE_HIT=1, KILL=2;

    static void encode(HitMarkerPacket packet,FriendlyByteBuf out) { out.writeByte(packet.kind); }
    static HitMarkerPacket decode(FriendlyByteBuf in) { return new HitMarkerPacket(in.readByte()); }

    static void handle(HitMarkerPacket packet,Supplier<NetworkEvent.Context> context) {
        var ctx=context.get();
        if(packet.kind>=HIT && packet.kind<=KILL)
            ctx.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->Client.show(packet.kind)));
        ctx.setPacketHandled(true);
    }

    private static final class Client {
        static void show(byte kind) { com.yourname.radaraddon.client.HitMarkerHud.receive(kind); }
    }
}
