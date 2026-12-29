package com.yourname.radaraddon.cannon.seat;

import com.yourname.radaraddon.cannon.BellyTurretAim;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

/** The lens travels with the hull. Never accept a client-reported impact or range. */
public record TurretInputPacket(int seatId, Vec3 lens, Vec3 direction) {
    static void encode(TurretInputPacket p, FriendlyByteBuf b) {
        b.writeVarInt(p.seatId);
        b.writeDouble(p.lens.x).writeDouble(p.lens.y).writeDouble(p.lens.z);
        b.writeFloat((float)p.direction.x).writeFloat((float)p.direction.y).writeFloat((float)p.direction.z);
    }
    static TurretInputPacket decode(FriendlyByteBuf b) {
        return new TurretInputPacket(b.readVarInt(), new Vec3(b.readDouble(),b.readDouble(),b.readDouble()), new Vec3(b.readFloat(),b.readFloat(),b.readFloat()));
    }
    static void handle(TurretInputPacket p, Supplier<NetworkEvent.Context> supplier) {
        var ctx = supplier.get();
        var pilot = ctx.getSender();
        if (pilot != null && Double.isFinite(p.lens.lengthSqr()) && BellyTurretAim.valid(p.direction) && Math.abs(p.direction.lengthSqr()-1)<.02)
            ctx.enqueueWork(() -> TurretControl.receive(pilot,p));
        ctx.setPacketHandled(true);
    }
    public static void send(int seatId, Vec3 lens, Vec3 direction) {
        if (lens!=null && BellyTurretAim.valid(direction)) SeatCannonNetwork.CHANNEL.sendToServer(new TurretInputPacket(seatId,lens,direction.normalize()));
    }
}
