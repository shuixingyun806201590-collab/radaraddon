package com.yourname.radaraddon.crew;

import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * CREW-P1b 3.6 (user 11-17: Soviet crew drill): the line in front of the vehicle. "К машине!" before mounting - the crew run to
 * their places 2.5 m in front of the hull (commander on the right flank, then gunner, driver), stand at attention until all are
 * in line or {@link CrewRules#FORM_GROUP_TIMEOUT}, then "По местам!" mounts them together; after getting out they line up the
 * same way for {@link CrewRules#FORM_HOLD_TICKS}. Front = the driver's seat facing (any crew seat otherwise), through the ship.
 * Ships only (a ground "vehicle" has no front). Server thread, memory only. Top-level.
 */
public final class CrewDrills {
    private CrewDrills() {}

    static final class Drill {
        final Set<UUID> members = new HashSet<>();
        final Set<UUID> arrived = new HashSet<>();
        long started;
    }

    /** Boarding drills by ship id. */
    private static final Map<Long, Drill> IN = new HashMap<>();

    /** Start the "К машине!" line for {@code crew} (in place order) boarding the ship of {@code seat}; false: no ship. */
    static boolean startIn(ServerLevel level, BlockPos seat, List<UUID> crew) {
        Object ship = VsPhysics.shipAt(level, seat);
        if (ship == null || crew.isEmpty()) return false;
        Drill d = new Drill();
        d.members.addAll(crew);
        d.started = level.getGameTime();
        IN.put(VsPhysics.shipId(ship), d);
        return true;
    }

    static void arrived(ServerLevel level, BlockPos seat, UUID crew) {
        Drill d = drill(level, seat);
        if (d != null) d.arrived.add(crew);
    }

    /** "По местам!": everybody still in the drill is in line, or the line waited long enough. */
    static boolean groupReady(ServerLevel level, BlockPos seat) {
        Drill d = drill(level, seat);
        if (d == null) return true;
        d.members.removeIf(u -> !CrewOrders.has(u) || CrewOrders.get(u).state != CrewBoardState.FORM_IN && !d.arrived.contains(u));
        return d.arrived.containsAll(d.members) || level.getGameTime() - d.started >= CrewRules.FORM_GROUP_TIMEOUT;
    }

    @Nullable
    private static Drill drill(ServerLevel level, BlockPos seat) {
        Object ship = VsPhysics.shipAt(level, seat);
        return ship == null ? null : IN.get(VsPhysics.shipId(ship));
    }

    static void clear() {
        IN.clear();
        FRONT.clear();
    }

    /** Code review C8 (TK-018 #1): a deleted / pooled ship keeps no drill. Server thread (from the route tick END). */
    static void shipGone(long shipId) {
        IN.remove(shipId);
        FRONT.remove(shipId);
    }

    /** C7: the vehicle's front, worked out once per ship and {@link #FRONT_TTL} ticks (it scans the ship's block entities). */
    private static final Map<Long, Object[]> FRONT = new HashMap<>();
    static final long FRONT_TTL = 40;

    // ------------------------------------------------------------------ the line

    /** The vehicle's forward direction in the world (horizontal, unit), or null. */
    @Nullable
    static Vec3 forward(ServerLevel level, BlockPos seat) {
        Object ship = VsPhysics.shipAt(level, seat);
        if (ship == null) return null;
        long id = VsPhysics.shipId(ship), now = level.getGameTime();
        Object[] c = FRONT.get(id);
        if (c != null && now - (Long) c[0] < FRONT_TTL) return (Vec3) c[1];
        Vec3 f = computeForward(level, seat, ship);
        FRONT.put(id, new Object[]{now, f});
        return f;
    }

    @Nullable
    private static Vec3 computeForward(ServerLevel level, BlockPos seat, Object ship) {
        Direction face = null;
        for (BlockPos p : CrewBoarding.vehicleSeats(level, seat)) {
            BlockState s = level.getBlockState(p);
            if (!(s.getBlock() instanceof CrewSeatBlock b)) continue;
            if (face == null || b.role() == CrewSeatAssign.ROLE_DRIVER) face = s.getValue(CrewSeatBlock.FACING);
        }
        if (face == null) return null;
        Vec3 d = VsPhysics.directionToWorld(ship, new Vec3(face.getStepX(), 0, face.getStepZ()), false);
        if (d == null) return null;
        Vec3 h = new Vec3(d.x, 0, d.z);
        return h.lengthSqr() < 1e-6 ? null : h.normalize();
    }

    /** Place {@code k} of {@code n} in the line in front of the vehicle (standable world ground), or null. */
    @Nullable
    static Vec3 slot(ServerLevel level, BlockPos seat, int k, int n) {
        Object ship = VsPhysics.shipAt(level, seat);
        Vec3 f = forward(level, seat);
        AABB box = ship == null ? null : VsPhysics.worldBounds(ship);
        if (f == null || box == null) return null;
        Vec3 c = box.getCenter();
        double half = Math.abs(f.x) * box.getXsize() / 2 + Math.abs(f.z) * box.getZsize() / 2;
        Vec3 right = new Vec3(-f.z, 0, f.x);
        Vec3 p = c.add(f.scale(half + CrewRules.FORM_DIST)).add(right.scale(CrewRules.formOffset(k, n)));
        return CrewSeats.stand(level, p.x, box.minY, p.z);
    }

    /** Yaw facing the vehicle's front (the line looks the way the vehicle does). */
    static float yaw(ServerLevel level, BlockPos seat) {
        Vec3 f = forward(level, seat);
        return f == null ? 0 : (float) Math.toDegrees(Math.atan2(-f.x, f.z));
    }
}
