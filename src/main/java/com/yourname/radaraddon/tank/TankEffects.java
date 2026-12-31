package com.yourname.radaraddon.tank;

import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

/** Server emits short-lived cues only. Traces carry displacement, other cues a unit direction. */
public record TankEffects(String event, int caliber, TankAmmoKind kind, Vec3 position, Vec3 dir,
                          int domain, boolean opened) {
    public static void emit(ServerLevel level, String event, int caliber, TankAmmoKind kind, Vec3 position, Vec3 dir) {
        emit(level,event,caliber,kind,position,dir,0,false);
    }
    static void emit(ServerLevel level, String event, int caliber, TankAmmoKind kind, Vec3 position, Vec3 dir,
                     int domain, boolean opened) {
        int radius = switch (event) {
            case "fire" -> 1800;
            case "impact", "bounce", "vent" -> 900;
            case "trace" -> 512;
            default -> 64;
        };
        TankEffects packet = new TankEffects(event,caliber,kind,position,dir,domain,opened);
        for (var player : level.players())
            if (com.yourname.radaraddon.vs2.VsPhysics.viewerPosition(player).distanceToSqr(position) <= radius*radius) TankNetwork.send(player,packet);
    }
    static void encode(TankEffects e, FriendlyByteBuf b) {
        b.writeUtf(e.event,16).writeByte(e.caliber).writeByte(e.kind == null ? -1 : e.kind.ordinal());
        b.writeDouble(e.position.x).writeDouble(e.position.y).writeDouble(e.position.z);
        b.writeFloat((float)e.dir.x).writeFloat((float)e.dir.y).writeFloat((float)e.dir.z);
        if (e.event.equals("impact") || e.event.equals("bounce")) b.writeByte(e.domain | (e.opened ? 4 : 0));
    }
    static TankEffects decode(FriendlyByteBuf b) {
        String event = b.readUtf(16);
        int caliber = b.readUnsignedByte(), kind = b.readByte();
        Vec3 pos = new Vec3(b.readDouble(),b.readDouble(),b.readDouble());
        Vec3 dir = new Vec3(b.readFloat(),b.readFloat(),b.readFloat());
        int contact = event.equals("impact") || event.equals("bounce") ? b.readUnsignedByte() : 0;
        if ((contact & 3) == 3 || contact > 6) throw new IllegalArgumentException("Invalid contact");
        return new TankEffects(event,caliber,kind<0 ? null : TankAmmoKind.values()[kind],pos,dir,contact & 3,(contact & 4) != 0);
    }
    static void handle(TankEffects e, Supplier<NetworkEvent.Context> context) {
        var ctx = context.get();
        ctx.enqueueWork(() -> com.yourname.radaraddon.tank.client.TankVisuals.receive(e));
        ctx.setPacketHandled(true);
    }
}
