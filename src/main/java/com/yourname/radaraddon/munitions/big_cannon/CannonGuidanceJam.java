package com.yourname.radaraddon.munitions.big_cannon;

import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.JammingRegistry;
import com.yourname.radaraddon.combat.LaunchIdentity;
import com.yourname.radaraddon.combat.ShipDamageEvents;
import com.yourname.radaraddon.ew.EwBurnThrough;
import com.yourname.radaraddon.ew.EwJamEval;
import com.yourname.radaraddon.ew.EwPodIndex;
import com.yourname.radaraddon.ew.GroundEwIndex;
import com.yourname.radaraddon.guidance.aam.DecoyBreakLock;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** Server-side lock gate shared by steering, proximity checks and cluster release. */
final class CannonGuidanceJam {
    private static final String LOST = "radaraddon_cannon_lock_lost";
    private static final String TICK = "radaraddon_cannon_check_tick";
    private static final String SHIP = "radaraddon_cannon_check_ship";

    private CannonGuidanceJam() {}

    static boolean lost(Entity round) {
        return lost(round.getPersistentData());
    }

    static boolean lost(CompoundTag tag) {
        return tag.getBoolean(LOST);
    }

    static boolean breaksLock(ServerLevel level, Entity round, VsShipCache.CachedShip target) {
        if (!VsPhysics.isLiveLevel(level) || target == null || target.id() == 0 || lost(round)) return true;
        CompoundTag tag = round.getPersistentData();
        long now = level.getGameTime();
        if (checked(tag, now, target.id())) return false;

        Vec3 pos = round.position();
        Vec3 delta = round.getDeltaMovement();
        if (VsPhysics.inShipyard(level, pos)) {
            var carrier = VsPhysics.deviceCarrier(level, round.blockPosition());
            if (carrier == null) return true; // No world fix this tick. Leave the CBC entity untouched.
            Vec3 end = VsPhysics.deviceWorldPoint(carrier, pos.x + delta.x, pos.y + delta.y, pos.z + delta.z);
            pos = VsPhysics.deviceWorldPoint(carrier, pos.x, pos.y, pos.z);
            delta = end.subtract(pos);
        }
        // The ship cache and EW closing-speed rules use blocks/second, CBC uses blocks/tick.
        Vec3 velocity = delta.scale(20.0);
        Vec3 point = target.predictedPos(now);
        long launcher = ShipDamageEvents.launchShipOf(round);
        if (launcher == 0) launcher = LaunchIdentity.fromShip(round);
        double range = pos.distanceTo(point);
        boolean blocked = GroundEwIndex.isAirJammed(level, pos, launcher)
                || GroundEwIndex.isAirJammed(level, point, launcher)
                // A ship jammer must reach the receiver. Testing its range at its own hull would always pass.
                || (JammingRegistry.isJamming(level, target.id(), pos, range)
                    && suppressed(level, launcher, pos, velocity))
                || (JammingRegistry.isVictimJammed(level, point)
                    && suppressed(level, launcher, point, target.vel()))
                || (EwPodIndex.decoyAim(level, target.id(), pos, point, target.vel()) != null
                    && level.random.nextFloat() < EwPodIndex.spoofMissileChance(level, target.id(),
                        EwBurnThrough.closing(pos, point, velocity, target.vel()), range))
                || DecoyBreakLock.tryBreakMissileRadar(level, round, target.id(), point, pos);
        return remember(tag, now, target.id(), blocked);
    }

    private static boolean suppressed(ServerLevel level, long launcher, Vec3 point, Vec3 velocity) {
        EwJamEval beam = EwJamEval.at(level, point, velocity);
        if (!beam.inBeam) return true; // Direct ship jammer already range-checked by the registry.
        if (beam.hdn) return false;
        var source = JammingRegistry.covering(level, point);
        return source == null || launcher == 0 || (launcher != source.jammerShipId
                && !IffRegistry.isFriend(level, launcher, source.jammerShipId));
    }

    static boolean checked(CompoundTag tag, long tick, long ship) {
        return tag.getLong(SHIP) == ship && tag.getLong(TICK) == tick;
    }

    /** A successful check can be reused by split() in the same tick. Loss lasts for the round's lifetime. */
    static boolean remember(CompoundTag tag, long tick, long ship, boolean blocked) {
        if (blocked) {
            tag.putBoolean(LOST, true);
            tag.remove("target_ship");
            tag.remove("split_aim_ship");
            tag.remove(SHIP);
            tag.remove(TICK);
        } else {
            if (tag.getLong(SHIP) != ship) tag.putLong(SHIP, ship);
            tag.putLong(TICK, tick);
        }
        return blocked;
    }
}
