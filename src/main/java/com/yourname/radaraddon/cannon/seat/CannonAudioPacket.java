package com.yourname.radaraddon.cannon.seat;

import com.yourname.radaraddon.cannon.AircraftCannonProfile;
import com.yourname.radaraddon.cannon.CannonSoundRules;
import com.yourname.radaraddon.network.SafeClientDispatch;
import com.yourname.radaraddon.vs2.ShipAnchorCodec;
import com.yourname.radaraddon.vs2.ShipAnchorPoint;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** The source is the installation cell, even when its moving muzzle is beyond client block range. */
public record CannonAudioPacket(ResourceLocation dimension, long source, AircraftCannonProfile gun,
                                int action, ShipAnchorPoint point) {
    public static final int SPIN = 0, FIRE = 1, STOP = 2, LOAD = 3, EMPTY = 4;
    public static final int BLAST = 5, PASS_SUB = 6, PASS_SUPER = 7, IMPACT = 8;
    public static final int STOPPED = 13, SKIP = 14, IGNITE = 15, INTERNAL = 16, AIRBURST = 17;
    private static final AircraftCannonProfile[] PROFILES = AircraftCannonProfile.values();

    static void encode(CannonAudioPacket p, FriendlyByteBuf b) {
        b.writeResourceLocation(p.dimension);
        b.writeLong(p.source);
        b.writeByte(p.gun.ordinal());
        b.writeByte(p.action);
        ShipAnchorCodec.write(b, p.point);
    }

    static CannonAudioPacket decode(FriendlyByteBuf b) {
        var dim = b.readResourceLocation();
        long pos = b.readLong();
        int id = b.readUnsignedByte(), cue = b.readUnsignedByte();
        var point = ShipAnchorCodec.read(b);
        if (id >= PROFILES.length || cue > AIRBURST || !point.sane())
            throw new IllegalArgumentException("Invalid cannon audio source");
        return new CannonAudioPacket(dim, pos, PROFILES[id], cue, point);
    }

    static void handle(CannonAudioPacket packet, Supplier<NetworkEvent.Context> supplier) {
        var context = supplier.get();
        context.enqueueWork(() -> SafeClientDispatch.run("com.yourname.radaraddon.cannon.client.CannonAudioClient",
                "receive", CannonAudioPacket.class, packet));
        context.setPacketHandled(true);
    }

    public void sendTo(net.minecraft.server.level.ServerPlayer player) {
        if (point.sane() && player.connection != null && !(player instanceof net.minecraftforge.common.util.FakePlayer))
            SeatCannonNetwork.CHANNEL.sendTo(this, player.connection.connection, NetworkDirection.PLAY_TO_CLIENT);
    }

    public void broadcast(ServerLevel level) {
        if (!point.sane()) return;
        int radius = switch (action) {
            case LOAD, EMPTY, SPIN, IGNITE -> CannonSoundRules.MECHANICAL_RANGE;
            case PASS_SUPER, PASS_SUB -> 24;
            default -> CannonSoundRules.range(gun);
        };
        for (var player : level.players()) {
            if (VsPhysics.viewerPosition(player).distanceToSqr(point.wx, point.wy, point.wz) <= radius * radius)
                sendTo(player);
        }
    }
}
