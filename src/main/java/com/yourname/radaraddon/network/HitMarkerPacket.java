package com.yourname.radaraddon.network;

import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

public record HitMarkerPacket(byte kind, String unitName) {
    public static final byte HIT=0, VEHICLE_HIT=1, KILL=2, FRIENDLY_HIT=3, FRIENDLY_KILL=4, HEADSHOT_KILL=5, VEHICLE_AIR_HIT=6;
    private static final int MAX_NAME=48;

    public HitMarkerPacket(byte kind) { this(kind,""); }

    public HitMarkerPacket {
        if(kind!=FRIENDLY_KILL || unitName==null)unitName="";
        else {
            unitName=unitName.replaceAll("§.|[§\\p{Cc}\\p{Cf}]","").strip();
            if(unitName.length()>MAX_NAME)
                unitName=unitName.substring(0,Character.isHighSurrogate(unitName.charAt(MAX_NAME-1))?MAX_NAME-1:MAX_NAME);
        }
    }

    static void encode(HitMarkerPacket packet,FriendlyByteBuf out) {
        out.writeByte(packet.kind);
        if(packet.kind==FRIENDLY_KILL)out.writeUtf(packet.unitName,MAX_NAME);
    }
    static HitMarkerPacket decode(FriendlyByteBuf in) {
        byte kind=in.readByte();
        return new HitMarkerPacket(kind,kind==FRIENDLY_KILL?in.readUtf(MAX_NAME):"");
    }

    static void handle(HitMarkerPacket packet,Supplier<NetworkEvent.Context> context) {
        var ctx=context.get();
        if(packet.kind>=HIT && packet.kind<=VEHICLE_AIR_HIT)
            ctx.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->Client.show(packet)));
        ctx.setPacketHandled(true);
    }

    private static final class Client {
        static void show(HitMarkerPacket packet) {
            com.yourname.radaraddon.client.HitMarkerHud.receive(packet.kind,packet.unitName);
        }
    }
}
