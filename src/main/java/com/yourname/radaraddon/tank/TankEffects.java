package com.yourname.radaraddon.tank;

import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

/** Server emits short-lived cues only. Traces carry displacement, other cues a unit direction. */
public record TankEffects(String event, int caliber, TankAmmoKind kind, Vec3 position, Vec3 dir) {
    public static void emit(ServerLevel level, String event, int caliber, TankAmmoKind kind, Vec3 position, Vec3 dir) {
        int radius = switch (event) {
            case "fire" -> 1800;
            case "impact", "bounce", "vent" -> 900;
            case "trace" -> 512;
            default -> 64;
        };
        TankEffects packet = new TankEffects(event,caliber,kind,position,dir);
        for (var player : level.players())
            if (com.yourname.radaraddon.vs2.VsPhysics.viewerPosition(player).distanceToSqr(position) <= radius*radius) TankNetwork.send(player,packet);
    }
    static void encode(TankEffects e, FriendlyByteBuf b) {
        b.writeUtf(e.event,16).writeByte(e.caliber).writeByte(e.kind == null ? -1 : e.kind.ordinal());
        b.writeDouble(e.position.x).writeDouble(e.position.y).writeDouble(e.position.z);
        b.writeFloat((float)e.dir.x).writeFloat((float)e.dir.y).writeFloat((float)e.dir.z);
    }
    static TankEffects decode(FriendlyByteBuf b) {
        String event = b.readUtf(16);
        int caliber = b.readUnsignedByte(), kind = b.readByte();
        return new TankEffects(event,caliber,kind<0 ? null : TankAmmoKind.values()[kind],
                new Vec3(b.readDouble(),b.readDouble(),b.readDouble()),new Vec3(b.readFloat(),b.readFloat(),b.readFloat()));
    }
    static void handle(TankEffects e, Supplier<NetworkEvent.Context> context) {
        var ctx = context.get();
        ctx.enqueueWork(() -> com.yourname.radaraddon.tank.client.TankVisuals.receive(e));
        ctx.setPacketHandled(true);
    }
}
