package com.yourname.radaraddon.cannon.seat;

import com.yourname.radaraddon.cannon.BellyTurretAim;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

/** Only transmit the view ray. Its origin, range and tracked point are resolved by the host. */
public record TurretInputPacket(int seatId, Vec3 direction) {
    static void encode(TurretInputPacket p, FriendlyByteBuf b) {
        b.writeVarInt(p.seatId);
        b.writeFloat((float)p.direction.x).writeFloat((float)p.direction.y).writeFloat((float)p.direction.z);
    }
    static TurretInputPacket decode(FriendlyByteBuf b) {
        return new TurretInputPacket(b.readVarInt(), new Vec3(b.readFloat(),b.readFloat(),b.readFloat()));
    }
    static void handle(TurretInputPacket p, Supplier<NetworkEvent.Context> supplier) {
        var ctx = supplier.get();
        var pilot = ctx.getSender();
        if (pilot != null && BellyTurretAim.valid(p.direction) && Math.abs(p.direction.lengthSqr()-1)<.02)
            ctx.enqueueWork(() -> TurretControl.receive(pilot,p));
        ctx.setPacketHandled(true);
    }
    public static void send(int seatId, Vec3 direction) {
        if (BellyTurretAim.valid(direction)) SeatCannonNetwork.CHANNEL.sendToServer(new TurretInputPacket(seatId,direction.normalize()));
    }
}
