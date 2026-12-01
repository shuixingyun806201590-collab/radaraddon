package com.yourname.radaraddon.crew;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * CREW-P3 (card 3.1, TK-018 4b): what the gunner function needs from a gun, whatever moves it. The crew layer sends a world
 * point to lay on, a trigger, the next round's kind and an explicit release; the back end ({@code crew/backend}, the only
 * crew package that may import the ground-AI gun classes) turns them into the mount's own law. Card review 8.1 B1:
 * {@link #present} and {@link #owner} never touch the mount (no side effect: the AI / a player may be laying it); the others
 * are called only while the gun is the crew's ({@link CrewGunRules#holdsMount}). Server thread. Top-level.
 */
public interface CrewGunBackend {
    /** The vehicle has a gun this back end can lay (assembled). Read-only. */
    boolean present(ServerLevel level, Object ship);
    default boolean directCrewControl() { return false; }
    default boolean automaticFire() { return false; }
    default boolean automaticFire(ServerLevel level,Object ship) { return automaticFire(); }
    default boolean simpleAmmo(ServerLevel level,Object ship) { return false; }
    default CrewWeaponTools tools(ServerLevel level,Object ship) { return CrewWeaponTools.NONE; }
    default void tool(ServerLevel level,Object ship,int action) {}
    default com.yourname.radaraddon.crew.backend.CrewRackTarget optical(ServerLevel level,Object ship) { return null; }
    default CrewGunBackend primaryWeapon() { return this; }
    default CrewWeaponTarget target(ServerLevel level,Object ship) { return CrewWeaponTarget.NONE; }
    default void target(ServerLevel level,Object ship,Vec3 point) {}
    default CrewWeaponProfile profile(ServerLevel level,Object ship) { return CrewWeaponProfile.NONE; }
    default void profile(ServerLevel level,Object ship,int choice) {}
    /** Providers override this to expose every physical mount. Legacy backends retain a single compatible entry. */
    default java.util.List<CrewWeaponMount> weapons(ServerLevel level,Object ship) {
        if(!present(level,ship)) return java.util.List.of();
        return java.util.List.of(new CrewWeaponMount(getClass().getName(),net.minecraft.network.chat.Component.translatable("crew.radaraddon.weapon_other"),net.minecraft.core.BlockPos.ZERO,this));
    }
    default boolean ownsMount(ServerLevel level,Object ship,net.minecraft.core.BlockPos pos) { return pos!=null && pos.equals(heldMount(level,ship)); }

    /**
     * Who else holds the gun: CrewGunRules.OWNER_FREE / OWNER_AI (our AI - a player gunner may take it, user 11-18 Q9) /
     * OWNER_HAND (a player's own hands) / OWNER_TAOV (a TAOV cannon controller - never taken over). Read-only.
     */
    int owner(ServerLevel level, Object ship);

    /** The gun sight (trunnion, a little above; CREW-P3S: the T0 scope's eyepiece when one hangs on the gun) in ship-local coordinates; null if unknown. */
    @Nullable
    Vec3 sightLocal(ServerLevel level, Object ship);

    /**
     * CREW-P3S (card 3.1): the T0 gun scope on this gun as the sight shows it ({@link CrewGunOptics#present} false = none; the
     * mount's pitch range / gun entity may still be filled), null = this back end knows no optics (the P3 sight). Read-only
     * like {@link #present} (no hold of the gun, never the scope's occupancy: the crew does not occupy it, review B1 (b')).
     */
    @Nullable
    default CrewGunOptics optics(ServerLevel level, Object ship) {
        return null;
    }

    /**
     * CREW-P3T (card 3.2): {ap, he, carts} this gun can be loaded from (the sight's counts, the ammo key's choice) when it has
     * stores of its own (a turret's); null (the default): the vehicle's containers ({@code CrewAmmoStore}). Read-only.
     */
    @Nullable
    default int[] rounds(ServerLevel level, Object ship, long now) {
        return null;
    }

    /** Lay on a world point this tick (rate-limited by the mount's own law; the fire control sets the range). */
    void aim(ServerLevel level, Object ship, Vec3 worldPoint, long tick);

    /**
     * SCOPE-M1 (card 3.3, CREW 11-18 3.7.1 #2): lay on a world point that moves at {@code velMps} (m/s, world; the target's
     * velocity for the lead). The default drops the velocity (a back end without a lead: superelevation only, card 6) - with a
     * zero velocity every back end must behave exactly as {@link #aim(ServerLevel, Object, Vec3, long)}.
     */
    default void aim(ServerLevel level, Object ship, Vec3 worldPoint, double[] velMps, long tick) {
        aim(level, ship, worldPoint, tick);
    }

    /**
     * SCOPE-M1 (card 3.7 #8c): the mount the crew lays now (shipyard), for {@link CrewGun#crewHolds}; null = unknown (then
     * never "held"). CREW-P3T: on a turret, its trunnion (the gun's control block).
     */
    @Nullable
    default net.minecraft.core.BlockPos heldMount(ServerLevel level, Object ship) {
        return null;
    }

    /**
     * SCOPE-M1 (card 3.3, review B1): the gun's flat-ground maximum range (blocks) - the M1 rangefinder sends a range to the fire
     * control only up to this; ≤ 0 = unknown ({@link CrewLaser#MAX_RANGE_FALLBACK}).
     */
    default double maxRange(ServerLevel level, Object ship) {
        return CrewLaser.MAX_RANGE_FALLBACK;
    }

    /** Fire if laid, loaded and steady; true = a round left the barrel. */
    boolean fire(ServerLevel level, Object ship, long tick);

    /** A previous trigger was accepted by a delayed native launcher. It must not be retried on another weapon. */
    default boolean firePending(ServerLevel level,Object ship) { return false; }

    /** Consume a delayed actual-shot receipt once; never requests another shot. */
    default boolean pollFire(ServerLevel level,Object ship,long tick) { return false; }

    /** CREW-DES-1: the gun's laying error now (deg; the fire control's own); NaN when unknown. Read-only. */
    default double aimErrorDeg(ServerLevel level, Object ship) {
        return Double.NaN;
    }

    /** CREW-DES-1 (LOADER-OPEN-1): an autoloader's loading window holds the elevation now (only the traverse follows). Read-only. */
    default boolean pitchHeld(ServerLevel level, Object ship) {
        return false;
    }

    /** The next round loaded is HE (true) or AP. */
    void he(ServerLevel level, Object ship, boolean he);

    /** Whether this gun exposes the crew AP / HE selection. Read-only, without claiming the gun. */
    default boolean supportsAmmoSelection(ServerLevel level, Object ship) { return false; }

    default boolean selectedHe(ServerLevel level, Object ship) { return false; }

    /** Once ramming starts, selecting a different round is forbidden until a shot leaves. */
    default boolean ammoLocked(ServerLevel level, Object ship) { return readout(level, ship).loaded(); }

    /** State for the sight's display. */
    CrewGunReadout readout(ServerLevel level, Object ship);

    /**
     * Nobody of the crew lays the gun any more. {@code stopMount}: the gun stays the crew's (gunner dead, sight closed) - hold
     * and stop the mount (no last speed left running); false: the AI / a player's own hands took it - drop the crew's fire
     * control and write nothing (the new writer writes; TK-018 #6, card review 8.1 B1).
     */
    void release(ServerLevel level, Object ship, long tick, boolean stopMount);

    /**
     * User 11-18 Q9: the gun is the crew's this tick (called every tick of {@link CrewGunRules#holdsMount}): any AI writer of
     * this gun must stay quiet (single writer). The first call of a hold also stops what the previous writer left running.
     */
    default void take(ServerLevel level, Object ship, long tick) {
    }

    /** The crew stopped holding the gun (after {@link #take} ticks): the AI writer, where there is one, lays it again. */
    default void letGo(ServerLevel level, Object ship, long tick) {
    }

    /** The ship is gone or pooled: drop anything kept for it. */
    default void forget(long shipId) {
    }

    /** Server stopping: drop everything (card review 8.3 M7). */
    default void clear() {
    }

    CrewGunBackend NONE = new CrewGunBackend() {
        public boolean present(ServerLevel level, Object ship) {
            return false;
        }

        public int owner(ServerLevel level, Object ship) {
            return CrewGunRules.OWNER_FREE;
        }

        @Nullable
        public Vec3 sightLocal(ServerLevel level, Object ship) {
            return null;
        }

        public void aim(ServerLevel level, Object ship, Vec3 worldPoint, long tick) {
        }

        public boolean fire(ServerLevel level, Object ship, long tick) {
            return false;
        }

        public void he(ServerLevel level, Object ship, boolean he) {
        }

        public CrewGunReadout readout(ServerLevel level, Object ship) {
            return CrewGunReadout.NONE;
        }

        public void release(ServerLevel level, Object ship, long tick, boolean stopMount) {
        }

        public CrewGunOptics optics(ServerLevel level, Object ship) {
            return CrewGunOptics.NONE;
        }
    };

    /**
     * CREW-P3S user 11-18 (card 3.4, Z1): write {@code rangeZero} (already 0..500) as the zero of the T0 scope hung on this
     * ship's gun, and read the optics afresh on the next {@link #optics} call (the same tick). False = no T0 scope on the mount
     * (nothing written). Called only for the crew's gunner at the sight ({@link CrewGunRules#zeroGun}).
     */
    default boolean zero(ServerLevel level, Object ship, int rangeZero) {
        return false;
    }

    /**
     * CREW-P3S user 11-18 (card 3.4, Z2): write {@code rangeZero} into the T0 scope item the player holds in {@code hand} now
     * (judged on receipt: a modern scope / anything else = false, nothing written). Not about a gun: a back end that knows the T0
     * scope item answers (crew/ itself may not name scope classes, layer contract); the first that returns true wins.
     */
    default boolean zeroHand(ServerPlayer player, InteractionHand hand, int rangeZero) {
        return false;
    }
}
