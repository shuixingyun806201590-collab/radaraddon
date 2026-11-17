package com.yourname.radaraddon.crew;

import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.ArrayList;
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
 * Ships only (a ground "vehicle" has no front). CREW-P1c: the line faces the player who gave the order and salutes him within
 * {@link CrewRules#SALUTE_DIST}; the commander reports to him (chat, Russian with the translation): line formed, crew ready
 * (all seated), out and formed up. Server thread, memory only. Top-level.
 */
public final class CrewDrills {
    private CrewDrills() {}

    static final class Drill {
        final Set<UUID> members = new HashSet<>();
        final Set<UUID> arrived = new HashSet<>();
        /** Line order (right flank first): the first one still there speaks. */
        final List<UUID> line = new ArrayList<>();
        @Nullable UUID issuer;
        long started, shipId;
        boolean formedSent;
        /** Frozen at "По местам!": who is mounting; who sat down. */
        @Nullable Set<UUID> mounting;
        final Set<UUID> seated = new HashSet<>();
    }

    /** Boarding drills by ship id; getting-out drills by ship id. */
    private static final Map<Long, Drill> IN = new HashMap<>(), OUT = new HashMap<>();
    /** Last report per ship and key (no chat flood). */
    private static final Map<String, Long> LAST_REPORT = new HashMap<>();

    /** Start the "К машине!" line for {@code crew} (in place order) boarding the ship of {@code seat}; false: no ship. */
    static boolean startIn(ServerLevel level, BlockPos seat, List<UUID> crew, @Nullable UUID issuer) {
        Drill d = start(level, seat, crew, issuer);
        if (d == null) return false;
        IN.put(d.shipId, d);
        return true;
    }

    /** The line after getting out (only for the "out and formed up" report). */
    static void startOut(ServerLevel level, BlockPos seat, List<UUID> crew, @Nullable UUID issuer) {
        Drill d = start(level, seat, crew, issuer);
        if (d != null) OUT.put(d.shipId, d);
    }

    @Nullable
    private static Drill start(ServerLevel level, BlockPos seat, List<UUID> crew, @Nullable UUID issuer) {
        Object ship = VsPhysics.shipAt(level, seat);
        if (ship == null || crew.isEmpty()) return null;
        Drill d = new Drill();
        d.members.addAll(crew);
        d.line.addAll(crew);
        d.issuer = issuer;
        d.started = level.getGameTime();
        d.shipId = VsPhysics.shipId(ship);
        return d;
    }

    static void arrived(ServerLevel level, BlockPos seat, UUID crew) {
        Drill d = drill(IN, level, seat);
        if (d != null) d.arrived.add(crew);
    }

    /** "По местам!": everybody still in the drill is in line, or the line waited long enough. P1c: all in line -> "formed". */
    static boolean groupReady(ServerLevel level, BlockPos seat) {
        Drill d = drill(IN, level, seat);
        if (d == null) return true;
        d.members.removeIf(u -> !CrewOrders.has(u) || CrewOrders.get(u).state != CrewBoardState.FORM_IN && !d.arrived.contains(u));
        boolean all = !d.members.isEmpty() && d.arrived.containsAll(d.members);
        if (all && !d.formedSent) {
            d.formedSent = true;
            report(level, d, "report_formed");
        }
        boolean ready = all || level.getGameTime() - d.started >= CrewRules.FORM_GROUP_TIMEOUT;
        if (ready && d.mounting == null) d.mounting = new HashSet<>(d.members);
        return ready;
    }

    /** P1c: a man of the boarding drill sat down; the last of them -> "crew ready" and the drill is over. */
    static void seated(ServerLevel level, BlockPos seat, UUID crew) {
        Drill d = drill(IN, level, seat);
        if (d == null || d.mounting == null) return;
        d.seated.add(crew);
        d.mounting.removeIf(u -> !d.seated.contains(u) && !CrewOrders.has(u));   // gave up / died: not waited for
        if (!d.mounting.isEmpty() && d.seated.containsAll(d.mounting)) {
            report(level, d, "report_ready");
            IN.remove(d.shipId);
        }
    }

    /** P1c: a man of the getting-out line is in his place; the last of them -> "out and formed up". */
    static void arrivedOut(ServerLevel level, BlockPos seat, UUID crew) {
        Drill d = drill(OUT, level, seat);
        if (d == null) return;
        d.arrived.add(crew);
        d.members.removeIf(u -> !d.arrived.contains(u) && (!CrewOrders.has(u)
                || CrewOrders.get(u).state != CrewBoardState.EXIT && CrewOrders.get(u).state != CrewBoardState.FORM_OUT));
        if (!d.members.isEmpty() && d.arrived.containsAll(d.members)) {
            report(level, d, "report_out");
            OUT.remove(d.shipId);
        }
    }

    /** The first man of the line still there tells the issuer (chat; once per ship and key within the repeat window). */
    private static void report(ServerLevel level, Drill d, String key) {
        long now = level.getGameTime();
        String k = d.shipId + "/" + key;
        Long last = LAST_REPORT.get(k);
        if (last != null && now - last < CrewRules.REPORT_REPEAT_TICKS) return;
        LAST_REPORT.put(k, now);
        Entity speaker = null;
        for (UUID u : d.line) {
            Entity e = level.getEntity(u);
            if (e != null && e.isAlive()) {
                speaker = e;
                break;
            }
        }
        ServerPlayer p = d.issuer == null ? null : level.getServer().getPlayerList().getPlayer(d.issuer);
        if (p != null && speaker != null) p.displayClientMessage(Component.translatable("crew.radaraddon." + key, speaker.getDisplayName()), false);
        CrewSeats.log("report %s ship %d by %s to %s", key, d.shipId, speaker == null ? "-" : speaker.getStringUUID(), p == null ? "-" : p.getGameProfile().getName());
    }

    @Nullable
    private static Drill drill(Map<Long, Drill> m, ServerLevel level, BlockPos seat) {
        Object ship = VsPhysics.shipAt(level, seat);
        return ship == null ? null : m.get(VsPhysics.shipId(ship));
    }

    static void clear() {
        IN.clear();
        OUT.clear();
        LAST_REPORT.clear();
        FRONT.clear();
    }

    /** Code review C8 (TK-018 #1): a deleted / pooled ship keeps no drill. Server thread (from the route tick END). */
    static void shipGone(long shipId) {
        IN.remove(shipId);
        OUT.remove(shipId);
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

    /** P1c: the player who gave the order, when he is here (online, alive, this dimension, within 64 m of {@code me}). */
    @Nullable
    static ServerPlayer issuerHere(ServerLevel level, CrewOrder o, @Nullable Vec3 me) {
        if (o.issuer == null || me == null) return null;
        ServerPlayer p = level.getServer().getPlayerList().getPlayer(o.issuer);
        if (p == null || !p.isAlive() || p.level() != level || p.position().distanceTo(me) > 64) return null;
        return p;
    }

    /** P1c: the line faces the issuer when he is here, the vehicle's front otherwise. */
    static float facing(ServerLevel level, CrewOrder o, @Nullable Vec3 me) {
        ServerPlayer p = issuerHere(level, o, me);
        if (p == null || me == null) return yaw(level, o.seat);
        double dx = p.getX() - me.x, dz = p.getZ() - me.z;
        return dx * dx + dz * dz < 1e-4 ? yaw(level, o.seat) : (float) Math.toDegrees(Math.atan2(-dx, dz));
    }

    /** P1c: the issuer is close enough to be saluted. */
    static boolean salute(ServerLevel level, CrewOrder o, @Nullable Vec3 me) {
        ServerPlayer p = issuerHere(level, o, me);
        return p != null && p.position().distanceTo(me) <= CrewRules.SALUTE_DIST;
    }
}
