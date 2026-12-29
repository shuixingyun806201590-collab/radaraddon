package com.yourname.radaraddon.tank;

import com.yourname.radaraddon.vs2.ShipRayQuery;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Server-thread queue. A shot contains only numeric flight state, IDs and the gun's built cell. */
@Mod.EventBusSubscriber(modid = "radaraddon")
public final class TankBallisticsManager {
    private static final Map<ServerLevel, List<TankShot>> FLIGHTS = new IdentityHashMap<>();
    private TankBallisticsManager() {}

    static float clearance(ServerLevel level, Vec3 pivot, Vec3 dir, Vec3 muzzle, double barrelLength) {
        // Start beyond the breech collision shape, including its moving stand-in.
        Vec3 exit = pivot.lerp(muzzle, .56 / (.5 + barrelLength));
        var obstruction = TankContact.first(level, exit, muzzle.add(dir.scale(.02)));
        if (obstruction == null) return (float) barrelLength;
        double scaled = pivot.distanceTo(obstruction.point()) * (barrelLength + .5) / Math.max(.001, pivot.distanceTo(muzzle));
        return (float) Math.max(0, scaled - .54);
    }

    static void fire(ServerLevel level, TankCannonBlockEntity gun, UUID operator, TankAmmoKind kind,
                     TankGunSpec spec, Vec3 pivot, Vec3 dir, Vec3 muzzle, double range) {
        Object ship = TankFeed.carrier(level, gun.getBlockPos());
        TankFlight path = new TankFlight(kind, muzzle, dir, range - muzzle.distanceTo(pivot));
        FLIGHTS.computeIfAbsent(level, l -> new ArrayList<>()).add(
                new TankShot(spec, path, operator, gun.getBlockPos(), VsPhysics.shipId(ship)));
        TankEffects.emit(level, "fire", spec.caliber(), kind, muzzle, dir);
        if (ship == null) return;
        Vec3 center = VsPhysics.worldPos(ship);
        double mass = VsPhysics.inertiaMass(ship);
        if (center == null || !Double.isFinite(mass) || mass < 1) return;
        Vec3 impulse = dir.scale(-Math.min(spec.recoilImpulse(), mass * 1.2));
        // VsPhysics applies the linear delta via VS2RecoilHelper and wakes the suspension before applying torque.
        VsPhysics.applyDeltaV(ship, impulse.scale(1 / mass));
        VsPhysics.applyTorque(ship, pivot.subtract(center).cross(impulse).scale(20));
    }

    @SubscribeEvent public static void tick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel sl)) return;
        List<TankShot> active = FLIGHTS.get(sl);
        if (active == null || !VsPhysics.isLiveLevel(sl)) return;
        try (var query = ShipRayQuery.open()) {
            for (int i = active.size() - 1; i >= 0; i--) {
                if (!active.get(i).tick(sl)) active.remove(i);
            }
        }
        if (active.isEmpty()) FLIGHTS.remove(sl);
    }

    @SubscribeEvent public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel sl) FLIGHTS.remove(sl);
    }
    @SubscribeEvent public static void stop(ServerStoppedEvent event) { FLIGHTS.clear(); }
}
