package com.yourname.radaraddon.bread.fx;

import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;

/** Cosmetic RPG / APS packets. Never creates an explosion or changes any damage state. */
public final class BreadCombatEffects {
    /** Packet delivery radius; terrain, fog and the client's particle budget still apply. */
    public static final double PARTICLE_RANGE = 768.0;

    private BreadCombatEffects() {}

    public static void particles(ServerLevel level, ParticleOptions type, Vec3 at, int count,
                                 double dx, double dy, double dz, double speed) {
        if (level == null || !VsPhysics.isLiveLevel(level) || !valid(at) || type == null || count < 0 || !Double.isFinite(dx) || !Double.isFinite(dy)
                || !Double.isFinite(dz) || !Double.isFinite(speed)) return;
        // The server's default sendParticles stops at 32 blocks. The long-distance packet also lets
        // vanilla flash particles reach the client's distance override, after our bounded viewer check.
        send(level, at, PARTICLE_RANGE, new ClientboundLevelParticlesPacket(type, true,
                at.x, at.y, at.z, (float) dx, (float) dy, (float) dz, (float) speed, count));
    }

    public static void sound(ServerLevel level, SoundEvent sound, SoundSource source, Vec3 at,
                             float volume, float pitch) {
        if (level == null || !VsPhysics.isLiveLevel(level) || sound == null || source == null || !valid(at) || !Float.isFinite(volume)
                || volume <= 0 || !Float.isFinite(pitch) || pitch <= 0) return;
        // Preserve the sound's native attenuation/range. Vanilla broadcasts use the raw player position,
        // which can remain in the shipyard while a Create seat is on a moving VS vehicle.
        send(level, at, sound.getRange(volume), new ClientboundSoundPacket(Holder.direct(sound), source,
                at.x, at.y, at.z, volume, pitch, level.random.nextLong()));
    }

    private static void send(ServerLevel level, Vec3 at, double range, Packet<?> packet) {
        if (level == null || !VsPhysics.isLiveLevel(level) || !valid(at)
                || !Double.isFinite(range) || range <= 0) return;
        double rangeSquared = range * range;
        for (ServerPlayer player : level.players()) {
            // TAOV fake pilots can be in this list without a live client/channel. Check before
            // resolving a seated viewer or sending packets (same contract as regional weather).
            if (!canReceive(player)) continue;
            Vec3 viewer = VsPhysics.viewerPosition(player);
            if (player.level() == level && valid(viewer) && viewer.distanceToSqr(at) <= rangeSquared) {
                player.connection.send(packet);
            }
        }
    }

    private static boolean canReceive(ServerPlayer player) {
        if (player == null || player instanceof FakePlayer || player.connection == null) return false;
        var connection = player.connection.connection;
        return connection != null && connection.channel() != null && connection.isConnected();
    }

    private static boolean valid(Vec3 at) {
        return at != null && Double.isFinite(at.x) && Double.isFinite(at.y) && Double.isFinite(at.z);
    }
}
