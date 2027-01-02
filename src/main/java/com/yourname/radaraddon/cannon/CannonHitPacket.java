package com.yourname.radaraddon.cannon;

import com.yourname.radaraddon.cannon.seat.SeatCannonNetwork;
import com.yourname.radaraddon.network.SafeClientDispatch;
import com.yourname.radaraddon.sfx.hit.HitSfxKind;
import com.yourname.radaraddon.sfx.hit.HitSfxMaterial;
import com.yourname.radaraddon.vs2.ShipAnchorCodec;
import com.yourname.radaraddon.vs2.ShipAnchorPoint;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

/** One contact or one delayed burst. Audio, visuals and trace cutoff share the same location. */
public record CannonHitPacket(ResourceLocation dimension, int id, AircraftCannonProfile gun, CannonAmmo ammo,
                              long sourceShip, ShipAnchorPoint point, HitSfxKind kind, HitSfxMaterial material,
                              Vec3 flight, Vec3 normal, CannonImpact.Burst burst, boolean tracer, boolean debris, int domain) {
    public static final int FX_RANGE = 1600;
    private static void unit(FriendlyByteBuf b,Vec3 v) {
        b.writeByte((int)Math.round(v.x*127)).writeByte((int)Math.round(v.y*127)).writeByte((int)Math.round(v.z*127));
    }
    private static Vec3 unit(FriendlyByteBuf b) {
        return new Vec3(b.readByte(),b.readByte(),b.readByte()).normalize();
    }

    public static void encode(CannonHitPacket p,FriendlyByteBuf b) {
        b.writeResourceLocation(p.dimension);
        b.writeVarInt(p.id);
        b.writeEnum(p.gun).writeEnum(p.ammo);
        b.writeVarLong(p.sourceShip);
        ShipAnchorCodec.write(b,p.point);
        b.writeEnum(p.kind).writeEnum(p.material);
        unit(b,p.flight);
        unit(b,p.normal);
        b.writeEnum(p.burst).writeBoolean(p.tracer).writeBoolean(p.debris).writeByte(p.domain);
    }

    public static CannonHitPacket decode(FriendlyByteBuf b) {
        var p=new CannonHitPacket(b.readResourceLocation(),b.readVarInt(),b.readEnum(AircraftCannonProfile.class),
                b.readEnum(CannonAmmo.class),b.readVarLong(),ShipAnchorCodec.read(b),b.readEnum(HitSfxKind.class),
                b.readEnum(HitSfxMaterial.class),unit(b),unit(b),b.readEnum(CannonImpact.Burst.class),
                b.readBoolean(),b.readBoolean(),b.readUnsignedByte());
        if (p.domain > 2 || !p.point.sane() || !p.gun.accepts(p.ammo) || p.burst!=CannonImpact.burst(p.ammo,
                p.burst==CannonImpact.Burst.INTERNAL,p.burst==CannonImpact.Burst.AIR))
            throw new IllegalArgumentException("Invalid cannon contact");
        return p;
    }

    public static void handle(CannonHitPacket p,Supplier<NetworkEvent.Context> supplier) {
        var ctx=supplier.get();
        ctx.enqueueWork(()->SafeClientDispatch.run("com.yourname.radaraddon.cannon.CannonImpactFx",
                "receive",CannonHitPacket.class,p));
        ctx.setPacketHandled(true);
    }

    Vec3 contactPosition(net.minecraft.world.level.Level level) {
        Vec3 contact = new Vec3(point.wx,point.wy,point.wz);
        if (!point.onShip() || burst == CannonImpact.Burst.AIR) return contact;
        Vec3 moving = com.yourname.radaraddon.vs2.ShipAnchor.resolve(level,point);
        // Keep the authoritative contact if a stale client transform places it far from the swept path.
        return moving.distanceToSqr(contact) <= 16*16 ? moving : contact;
    }

    void broadcast(ServerLevel level) {
        for (var player:level.players()) {
            if (player.connection==null || player instanceof net.minecraftforge.common.util.FakePlayer) continue;
            if (VsPhysics.viewerPosition(player).distanceToSqr(point.wx,point.wy,point.wz)<=FX_RANGE*FX_RANGE)
                SeatCannonNetwork.hit(player,this);
        }
    }
}
