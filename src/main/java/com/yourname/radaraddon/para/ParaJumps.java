package com.yourname.radaraddon.para;

import com.yourname.radaraddon.crew.CrewRules;
import com.yourname.radaraddon.crew.CrewSeatEntity;
import com.yourname.radaraddon.crew.CrewSeats;
import com.yourname.radaraddon.hullwalk.ShipCells;
import com.yourname.radaraddon.hullwalk.ShipRoute;
import com.yourname.radaraddon.hullwalk.ShipRouteOptions;
import com.yourname.radaraddon.hullwalk.ShipRouteStep;
import com.yourname.radaraddon.hullwalk.mc.HullSnapshot;
import com.yourname.radaraddon.parachute.NpcParachutes;
import com.yourname.radaraddon.parachute.ParachuteEntity;
import com.yourname.radaraddon.parachute.ParachuteLandEvent;
import com.yourname.radaraddon.parachute.ParachutePacks;
import com.yourname.radaraddon.parachute.StaticLineCableBlockEntity;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * PA-2 (card 3.1 / 3.2): the drop. Every 10 t the loaded paratroopers sitting in troop seats are grouped by plane (review 8.1
 * M7); a flying plane heading for a drop zone gets a plan (IDLE: door, cable, stick in jump order); RED once the zone is nearer
 * than the stick needs to get up and queue ({@link ParaJumpRules#redLead}): one gets up every 10 t on a jump order (a
 * {@link ParaBoarding} carrier to the jump door's inside cell, his seat kept, M2); GREEN in the zone and high enough: one out
 * every {@link ParaJumpRules#JUMP_GAP}, each re-checked first (H3) - hooked up at the door
 * ({@link NpcParachutes#hookAtDoor}, the sill his deck), speed zeroed, put on the outside cell's world point (H1 / H2); HOLD
 * when it goes bad; BACK (to the seats) after {@link ParaJumpRules#RED_TIMEOUT} ticked ticks without a jump or once the plane
 * is down; DONE when every one is out or back. In flight nobody is ever set down outside the cabin (B1). Server thread, memory
 * only. Top-level.
 */
public final class ParaJumps {
    private ParaJumps() {}

    static final int DISCOVER_EVERY = 10;
    static final long STAND_GAP_TICKS = Math.round(ParaJumpRules.STAND_GAP_SEC * 20);
    /** An IDLE plan is worked out again this often (the plane turns, seats change). */
    static final long PREP_TICKS = 100;
    /** No plan before the zone is this near: the red lead with a walk this long (s). */
    static final double PREP_WALK_SEC = 30;
    /** After a plan ends, none for the same plane this long. */
    static final long COOLDOWN_TICKS = 600;
    /** A jumper with no landing event and no canopy any more is let go after this (PC-7: the event may not come). */
    static final long JUMPED_TIMEOUT = 1200;
    /** A canopy pulled for a trooper left in the air (B1) is tried this many ticks. */
    static final long PULL_TRIES = 20;
    /** No jump while the plane sinks faster than this (m/s = 0.3 blocks a tick; code review 8.3 M2). */
    static final double SINK_LIMIT = 6.0;

    private static final Map<Long, ParaJumpPlan> PLANS = new LinkedHashMap<>();
    private static final Map<Long, Long> COOLDOWN = new HashMap<>();
    private static final Map<Long, String> NOTICE = new HashMap<>();
    /** M5: who is out of the door (jump tick) - memory only; the entity itself saves IDLE / FOLLOW. */
    private static final Map<UUID, Long> JUMPED = new LinkedHashMap<>();
    private static final Map<UUID, ResourceKey<Level>> JUMPED_DIM = new HashMap<>();
    /** PA-3 K4: ticks running a jumper has been out of the door on no line, no pack armed, under no canopy. */
    private static final Map<UUID, Integer> LOOSE = new HashMap<>();
    private static final Map<UUID, Long> PULL = new LinkedHashMap<>();

    static void log(String fmt, Object... a) {
        ParaCarrierTicker.log("[jump] " + fmt, a);
    }

    // ------------------------------------------------------------------ flight / ground

    /**
     * Review 8.1 B1: the plane is flying - faster than {@link ParaJumpRules#FLIGHT_MS}, or its lowest point more than
     * {@link ParaJumpRules#GROUNDED_SILL} over the ground under it; unknown ground counts as flying.
     */
    public static boolean inFlight(ServerLevel level, @Nullable Object ship) {
        if (ship == null) return false;
        double speed = VsPhysics.linearVelocity(ship).length();
        if (!(speed <= ParaJumpRules.FLIGHT_MS)) return true;
        return ParaJumpRules.inFlight(speed, bottomAboveGround(level, ship));
    }

    /** The plane's world box bottom over the highest ground under its corners and centre; NaN when unknown. */
    static double bottomAboveGround(ServerLevel level, Object ship) {
        AABB b = VsPhysics.worldBounds(ship);
        if (b == null) return Double.NaN;
        double[][] cols = {{b.minX, b.minZ}, {b.minX, b.maxZ}, {b.maxX, b.minZ}, {b.maxX, b.maxZ}, {(b.minX + b.maxX) / 2, (b.minZ + b.maxZ) / 2}};
        double g = Double.NEGATIVE_INFINITY;
        for (double[] c : cols) {
            double y = groundY(level, c[0], c[1]);
            if (Double.isNaN(y)) return Double.NaN;
            g = Math.max(g, y);
        }
        return b.minY - g;
    }

    /** Feet height on the ground of the world column (x, z), read only from an already loaded chunk (M6); NaN unknown. */
    static double groundY(ServerLevel level, double x, double z) {
        if (!ParaRules.inWorld(x, z)) return Double.NaN;
        int bx = Mth.floor(x), bz = Mth.floor(z);
        LevelChunk ch = level.getChunkSource().getChunkNow(bx >> 4, bz >> 4);
        if (ch == null) return Double.NaN;
        return ch.getHeight(Heightmap.Types.MOTION_BLOCKING, bx & 15, bz & 15) + 1;
    }

    /** The jump door's outside cell (centre, feet) as a world point, or null. */
    @Nullable
    static Vec3 outside(ParaJumpPlan p, Object ship) {
        Vec3 w = ParaBoarding.world(ship, p.snap, p.doorStation[0] + 0.5, p.doorStation[1], p.doorStation[2] + 0.5);
        return w != null && ParaRules.inWorld(w.x, w.z) ? w : null;
    }

    /**
     * PA-3 container 11-18 (ParaJumpRules.exitClear): the jumper's point out of the door, pushed along the door's way out by
     * two ticks of the aircraft's travel (at most 4) - only through cells clear in the hull snapshot (head and feet) and a
     * world box free of blocks; where not, as far as it is clear, down to the outside cell itself.
     */
    static Vec3 clearOut(ServerLevel level, ParaJumpPlan p, Object ship, ParatrooperEntity t, ShipRouteStep in, Vec3 out) {
        int dx = Integer.signum(p.doorStation[0] - in.x), dz = Integer.signum(p.doorStation[2] - in.z);
        // code review 8.4 M1: a side door's push stays inside the columns its clearance sweep looked at
        AABB wb = VsPhysics.worldBounds(ship);
        int[] aft = aftLocal(ship, wb == null ? out : wb.getCenter(), VsPhysics.linearVelocity(ship));
        double k = ParaJumpRules.exitPush(VsPhysics.linearVelocity(ship).horizontalDistance() / 20.0, ParaJumpRules.sideDoor(dx, dz, aft[0], aft[1]));
        if (k <= 0 || dx == 0 && dz == 0) return out;
        int sx = p.doorStation[0], sy = p.doorStation[1], sz = p.doorStation[2];
        for (int s = 1; s <= (int) Math.ceil(k); s++) {
            if (p.snap.cells.blocks(sx + dx * s, sy, sz + dz * s) || p.snap.cells.blocks(sx + dx * s, sy + 1, sz + dz * s)) {
                k = Math.min(k, s - 1);
                break;
            }
        }
        for (; k > 0; k -= 0.5) {
            Vec3 w = ParaBoarding.world(ship, p.snap, sx + 0.5 + dx * k, sy, sz + 0.5 + dz * k);
            if (w != null && ParaRules.inWorld(w.x, w.z) && level.noCollision(t, t.getType().getDimensions().makeBoundingBox(w))) return w;
        }
        return out;
    }

    static double sillAboveGround(ServerLevel level, @Nullable Vec3 out) {
        if (out == null) return Double.NaN;
        double g = groundY(level, out.x, out.z);
        return Double.isNaN(g) ? Double.NaN : out.y - g;
    }

    /** The flight's aft direction in the ship's grid: ground speed taken into ship-local by two points (M6). */
    static int[] aftLocal(Object ship, Vec3 c, Vec3 v) {
        Vec3 h = new Vec3(v.x, 0, v.z);
        if (h.length() < ParaJumpRules.STILL_MS) return new int[]{0, 0};
        Vec3 a = VsPhysics.pointToLocal(ship, c, false), b = VsPhysics.pointToLocal(ship, c.add(h.normalize()), false);
        if (a == null || b == null) return new int[]{0, 0};
        return ParaDoors.aft(b.x - a.x, b.z - a.z);
    }

    // ------------------------------------------------------------------ the tick

    public static void tickEnd(MinecraftServer server) {
        boolean tenth = server.getTickCount() % DISCOVER_EVERY == 0;
        tickPulls(server);
        tickLoose(server);                                                   // code review 8.4 H1: every tick, not every tenth
        if (tenth) {
            discover(server);
            tickJumped(server);
        }
        for (ParaJumpPlan p : new ArrayList<>(PLANS.values())) step(server, p, tenth);
    }

    /** M7: the paratroopers sitting in troop seats, by plane; a plane with none of its own plan and zones about gets one. */
    static void discover(MinecraftServer server) {
        if (ParaContent.PARATROOPER == null || ParaContent.TROOP_SEAT == null) return;
        for (ServerLevel level : server.getAllLevels()) {
            List<ParaZone> zones = ParaZones.in(level.dimension());
            if (zones.isEmpty()) continue;
            long now = level.getGameTime();
            Map<Long, Object> ships = new LinkedHashMap<>();
            Map<Long, List<ParatrooperEntity>> who = new LinkedHashMap<>();
            Map<UUID, BlockPos> seats = new HashMap<>();
            for (ParatrooperEntity t : level.getEntities(ParaContent.PARATROOPER, e -> e.isAlive() && e.getVehicle() instanceof CrewSeatEntity)) {
                if (ParaBoarding.has(t.getUUID()) || JUMPED.containsKey(t.getUUID())) continue;
                BlockPos seat = ((CrewSeatEntity) t.getVehicle()).seatPos();
                if (seat == null || level.getBlockState(seat).getBlock() != ParaContent.TROOP_SEAT) continue;
                Object ship = VsPhysics.shipAt(level, seat);
                if (ship == null) continue;
                long id = VsPhysics.shipId(ship);
                if (PLANS.containsKey(id) || COOLDOWN.getOrDefault(id, Long.MIN_VALUE) > now) continue;
                ships.put(id, ship);
                who.computeIfAbsent(id, k -> new ArrayList<>()).add(t);
                seats.put(t.getUUID(), seat.immutable());
            }
            for (Map.Entry<Long, Object> en : ships.entrySet()) prep(level, en.getValue(), who.get(en.getKey()), seats, zones, now);
        }
    }

    /** The zone the plane reaches first and the seconds to it (+inf: none ahead). */
    @Nullable
    static ParaZone ahead(List<ParaZone> zones, @Nullable Vec3 c, Vec3 v, double[] etaOut) {
        etaOut[0] = Double.POSITIVE_INFINITY;
        if (c == null) return null;
        ParaZone best = null;
        for (ParaZone z : zones) {
            double e = ParaJumpRules.eta(c.x, c.z, v.x, v.z, z.x(), z.z(), z.r());
            if (e < etaOut[0]) {
                etaOut[0] = e;
                best = z;
            }
        }
        return best;
    }

    /** IDLE plan for a flying plane near enough a zone: the jump door (ParaDoors), its cable, the stick nearest the door first. */
    static void prep(ServerLevel level, Object ship, List<ParatrooperEntity> troopers, Map<UUID, BlockPos> seats, List<ParaZone> zones, long now) {
        long id = VsPhysics.shipId(ship);
        if (!inFlight(level, ship)) return;
        AABB wb = VsPhysics.worldBounds(ship);
        Vec3 c = wb == null ? null : wb.getCenter(), v = VsPhysics.linearVelocity(ship);
        double[] eta = new double[1];
        ParaZone zone = ahead(zones, c, v, eta);
        if (zone == null || !(eta[0] <= ParaJumpRules.redLead(troopers.size(), PREP_WALK_SEC))) return;
        HullSnapshot snap = HullSnapshot.take(level, ship);
        if (snap == null) return;
        List<UUID> owners = new ArrayList<>();
        Map<UUID, UUID> ownerOf = new HashMap<>();
        for (ParatrooperEntity t : troopers) {
            UUID o = t.owner() == null ? t.getUUID() : t.owner();
            ownerOf.put(t.getUUID(), o);
            if (!owners.contains(o)) owners.add(o);
        }
        List<int[]> cables = cables(level, ship, snap);
        int[] aft = aftLocal(ship, c, v);
        ParaDoorPick pick = ParaDoors.pick(snap.cells, cables, aft[0], aft[1], ParaRules.ROUTE_NODES);
        if (!pick.ok()) {
            notice(level, id, owners, "para.radaraddon.jump.door_" + doorKey(pick.code));
            COOLDOWN.put(id, now + PREP_TICKS);
            log("ship %d: no jump door (%s; cables %d, aft %d,%d)", id, ParaDoors.why(pick.code), cables.size(), aft[0], aft[1]);
            return;
        }
        int[] cb = nearestCable(cables, pick.door.x, pick.door.y, pick.door.z);
        // the stick: nearest the door first (route time from the door); a seat the door cannot reach stays seated
        List<int[]> from = new ArrayList<>();
        from.add(pick.door.station());
        Map<UUID, Double> sec = new HashMap<>();
        List<UUID> order = new ArrayList<>();
        int unreachable = 0;
        for (ParatrooperEntity t : troopers) {
            BlockPos s = seats.get(t.getUUID());
            List<ShipRouteStep> r = ShipRoute.search(snap.cells, from, null, ShipRoute.seatGoal(ParaBoarding.local(snap, s)), ParaRules.ROUTE_NODES, ShipRouteOptions.PARA);
            if (r == null || r.size() < 3) {
                unreachable++;
                continue;
            }
            order.add(t.getUUID());
            sec.put(t.getUUID(), walkSec(r));
        }
        if (order.isEmpty()) {
            notice(level, id, owners, "para.radaraddon.jump.door_no_route");
            COOLDOWN.put(id, now + PREP_TICKS);
            log("ship %d: door %s reaches none of %d seats", id, pick.door, troopers.size());
            return;
        }
        order.sort((a, b) -> Double.compare(sec.get(a), sec.get(b)));
        double last = sec.get(order.get(order.size() - 1));
        ParaJumpPlan p = new ParaJumpPlan(id, level.dimension(), snap, pick.door, snap.yard(cb[0], cb[1], cb[2]), zone, order, seats, ownerOf, last, now);
        PLANS.put(id, p);
        if (unreachable > 0) notice(level, id, owners, "para.radaraddon.jump.unreachable", unreachable);
        log("ship %d plan: door %s cable %s (%.1f) stick %d (unreachable %d) last walk %.1f s, zone (%.0f, %.0f) r %.0f eta %.1f s aft %d,%d",
                id, pick.door, p.cable.toShortString(), pick.cableDist, p.n, unreachable, last, zone.x(), zone.z(), zone.r(), eta[0], aft[0], aft[1]);
    }

    /** Seconds the carrier takes from the seat to the door's inside cell (the boarding route less its outside leg). */
    static double walkSec(List<ShipRouteStep> boarding) {
        double ticks = 0;
        for (int k = 2; k < boarding.size(); k++) ticks += 1.0 / ParaRules.speedFor(boarding.get(k).action);
        return ticks / 20.0;
    }

    /** Static line cable cells of the plane (snapshot-local): loaded block entities only. */
    static List<int[]> cables(ServerLevel level, Object ship, HullSnapshot snap) {
        List<int[]> out = new ArrayList<>();
        AABB b = VsPhysics.localBounds(ship);
        if (b == null) return out;
        ExistingBlockEntities.forEachBox(level, (int) Math.floor(b.minX), (int) Math.floor(b.minY), (int) Math.floor(b.minZ),
                (int) Math.floor(b.maxX), (int) Math.floor(b.maxY), (int) Math.floor(b.maxZ), be -> {
                    if (be instanceof StaticLineCableBlockEntity) out.add(ParaBoarding.local(snap, be.getBlockPos()));
                });
        return out;
    }

    /** The cable cell nearest the pack of one standing at the door's inside cell (as ParaDoors.cableDist). */
    static int[] nearestCable(List<int[]> cables, int x, int y, int z) {
        double px = x + 0.5, py = y + ParaDoors.PACK_UP, pz = z + 0.5, bd = Double.POSITIVE_INFINITY;
        int[] best = cables.get(0);
        for (int[] cb : cables) {
            double dx = cb[0] + 0.5 - px, dy = cb[1] + 0.5 - py, dz = cb[2] + 0.5 - pz, d = dx * dx + dy * dy + dz * dz;
            if (d < bd) {
                bd = d;
                best = cb;
            }
        }
        return best;
    }

    static String doorKey(int code) {
        return switch (code) {
            case ParaDoors.NO_CABLE -> "no_cable";
            case ParaDoors.NO_DOOR -> "no_door";
            case ParaDoors.TOO_FAR -> "too_far";
            case ParaDoors.NO_ROUTE -> "no_route";
            case ParaDoors.NO_CLEARANCE -> "no_clearance";
            default -> "no_door";
        };
    }

    static void step(MinecraftServer server, ParaJumpPlan p, boolean tenth) {
        ServerLevel level = server.getLevel(p.dim);
        Object ship = level == null ? null : VsPhysics.loadedShipById(level, p.shipId);
        if (level == null || ship == null) {
            // its jumpers' orders end through ParaBoarding (K4: last world point, canopy pulled - B1)
            finish(level, p, "the plane is gone");
            return;
        }
        long now = level.getGameTime();
        refresh(level, p);
        AABB wb = VsPhysics.worldBounds(ship);
        Vec3 c = wb == null ? null : wb.getCenter(), v = VsPhysics.linearVelocity(ship);
        double[] eta = new double[1];
        ParaZone z = ahead(ParaZones.in(p.dim), c, v, eta);
        if (z != null) p.zone = z;
        boolean flying = inFlight(level, ship);
        boolean ticking = c != null && level.isPositionEntityTicking(BlockPos.containing(c));
        switch (p.state) {
            case ParaJumpPlan.IDLE -> idle(level, p, ship, c, v, eta[0], flying, now);
            case ParaJumpPlan.RED -> {
                if (!flying) {
                    toBack(level, p, ship, "down", now);
                    return;
                }
                standUp(level, p, ship, now);
                String why = bad(level, p, ship, false, eta[0]);
                if (why.isEmpty()) {
                    green(level, p, now);
                    return;
                }
                if (!"zone".equals(why)) say(level, p, why);
                if (ticking && ++p.waitTicks >= ParaJumpRules.RED_TIMEOUT) toBack(level, p, ship, "timeout", now);
            }
            case ParaJumpPlan.GREEN -> {
                if (!flying) {
                    toBack(level, p, ship, "down", now);
                    return;
                }
                standUp(level, p, ship, now);
                String why = bad(level, p, ship, !p.jumped.isEmpty(), eta[0]);
                if (!why.isEmpty()) {
                    enter(p, ParaJumpPlan.HOLD, now);
                    NpcParachutes.greenLight(level, p.cable, false);
                    say(level, p, why);
                    log("ship %d HOLD (%s): %s", p.shipId, why, p);
                    return;
                }
                if (settled(p, false)) {
                    finish(level, p, "all out");
                    return;
                }
                if (ticking && ++p.waitTicks >= ParaJumpRules.RED_TIMEOUT) {
                    toBack(level, p, ship, "timeout", now);           // nobody out of the door for a minute (stuck queue)
                    return;
                }
                doorAhead(level, p, now);                                       // PA-3 H1: IN_DOOR from JUMP_GAP - 6
                if (now - p.lastJumpAt >= ParaJumpRules.JUMP_GAP) jumpNext(level, p, ship, now);
            }
            case ParaJumpPlan.HOLD -> {
                if (!flying) {
                    toBack(level, p, ship, "down", now);
                    return;
                }
                String why = bad(level, p, ship, !p.jumped.isEmpty(), eta[0]);
                if (why.isEmpty()) {
                    green(level, p, now);
                    return;
                }
                say(level, p, why);
                if (ticking && ++p.waitTicks >= ParaJumpRules.RED_TIMEOUT) toBack(level, p, ship, "timeout", now);
            }
            case ParaJumpPlan.BACK -> {
                if (settled(p, true)) finish(level, p, "back");
            }
            default -> PLANS.remove(p.shipId);
        }
        if (tenth && p.state != ParaJumpPlan.IDLE) conserve(level, p);
    }

    static void idle(ServerLevel level, ParaJumpPlan p, Object ship, @Nullable Vec3 c, Vec3 v, double eta, boolean flying, long now) {
        if (now - p.preppedAt >= PREP_TICKS || !flying || !stillSeated(level, p)) {
            PLANS.remove(p.shipId);                                           // worked out again at the next discovery
            return;
        }
        double lead = ParaJumpRules.redLead(p.n, p.lastRouteSec);
        if (!ParaJumpRules.redNow(eta, lead)) return;
        double h = sillAboveGround(level, outside(p, ship));
        if (!ParaJumpRules.highEnough(h)) {
            List<UUID> o = new ArrayList<>(p.owners);
            if (Double.isNaN(h)) notice(level, p.shipId, o, "para.radaraddon.jump.ground_unknown");
            else notice(level, p.shipId, o, "para.radaraddon.jump.too_low", Math.round(h), Math.round(ParaJumpRules.MIN_ALT));
            return;
        }
        int k = c == null ? p.n : ParaJumpRules.fits(p.n, ParaJumpRules.chordSec(c.x, c.z, v.x, v.z, p.zone.x(), p.zone.z(), p.zone.r()));
        enter(p, ParaJumpPlan.RED, now);
        NOTICE.remove(p.shipId);
        NpcParachutes.greenLight(level, p.cable, false);
        tellAll(level, p, "para.radaraddon.jump.red", p.n, String.format(Locale.ROOT, "%.0f", eta));
        if (k < p.n) tellAll(level, p, "para.radaraddon.jump.only_k", k, p.n);
        log("ship %d RED: eta %.1f s lead %.1f s sill %.1f over ground, %d of %d inside the zone, speed %.1f m/s", p.shipId, eta, lead, h, k, p.n,
                Math.hypot(v.x, v.z));
    }

    static boolean stillSeated(ServerLevel level, ParaJumpPlan p) {
        for (UUID u : p.stick.keySet()) {
            Entity e = level.getEntity(u);
            if (!(e instanceof ParatrooperEntity t) || !t.isAlive() || !(t.getVehicle() instanceof CrewSeatEntity) || ParaBoarding.has(u)) return false;
        }
        return true;
    }

    static void green(ServerLevel level, ParaJumpPlan p, long now) {
        boolean first = p.state == ParaJumpPlan.RED;
        enter(p, ParaJumpPlan.GREEN, now);
        p.said = "";
        NpcParachutes.greenLight(level, p.cable, true);
        if (first) tellAll(level, p, "para.radaraddon.jump.green");
        log("ship %d GREEN: %s", p.shipId, p);
    }

    static void enter(ParaJumpPlan p, int state, long now) {
        p.state = state;
        p.stateAt = now;
        p.waitTicks = 0;
    }

    /**
     * Why the stick may not jump now ("" = it may; H3: checked before each jumper): in the zone (until the first is out,
     * D-A10), the sill high enough over known ground, the cable there, the door cells open, the way out aft still clear
     * (the plane may have turned), the outside cell entity-ticking.
     */
    static String bad(ServerLevel level, ParaJumpPlan p, Object ship, boolean started, double eta) {
        if (!started && !(eta <= 0)) return "zone";
        Vec3 out = outside(p, ship);
        if (out == null) return "door";
        double h = sillAboveGround(level, out);
        if (Double.isNaN(h)) return "ground_unknown";
        if (!ParaJumpRules.highEnough(h)) return "too_low";
        if (!(ExistingBlockEntities.get(level, p.cable) instanceof StaticLineCableBlockEntity)) return "no_cable";
        if (!doorOpen(level, p)) return "door_blocked";
        AABB wb = VsPhysics.worldBounds(ship);
        int[] aft = aftLocal(ship, wb == null ? out : wb.getCenter(), VsPhysics.linearVelocity(ship));
        if (!ParaDoors.clearBehind(p.snap.cells, p.door, aft[0], aft[1])) return "clearance";
        if (!level.isPositionEntityTicking(BlockPos.containing(out))) return "not_ticking";
        // PA-2 code review 8.3 M2: sinking faster than a jumper falls in his first ticks keeps him above the deck and unarmed
        if (VsPhysics.linearVelocity(ship).y < -SINK_LIMIT) return "sinking";
        return "";
    }

    /** The door's inside and outside cells, feet and head, read again: no solid / half block. */
    static boolean doorOpen(ServerLevel level, ParaJumpPlan p) {
        int[][] cells = {p.door.inside(), p.doorStation};
        for (int[] q : cells)
            for (int dy = 0; dy <= 1; dy++) {
                char ch = p.snap.reread(level, q[0], q[1] + dy, q[2]);
                if (ch == ShipCells.SOLID || ch == ShipCells.HALF) return false;
            }
        return true;
    }

    /** Who of the stick is up, back or lost now (their orders end or turn without the plan). */
    static void refresh(ServerLevel level, ParaJumpPlan p) {
        for (UUID u : p.stick.keySet()) {
            if (!p.open(u)) continue;
            Entity e = level.getEntity(u);
            if (!(e instanceof ParatrooperEntity t) || !t.isAlive()) {
                p.lost.add(u);
                continue;
            }
            ParaOrder o = ParaBoarding.get(u);
            if (p.up.contains(u) ? o == null || !o.jump : o != null) p.back.add(u);
        }
    }

    /** The next of the stick still seated gets up (one every 10 t, nearest the door first) on a jump order. */
    static void standUp(ServerLevel level, ParaJumpPlan p, Object ship, long now) {
        if (now < p.nextStandAt) return;
        for (Map.Entry<UUID, BlockPos> en : p.stick.entrySet()) {
            UUID u = en.getKey();
            if (!p.open(u) || p.up.contains(u)) continue;
            p.nextStandAt = now + STAND_GAP_TICKS;
            if (!(level.getEntity(u) instanceof ParatrooperEntity t) || !(t.getVehicle() instanceof CrewSeatEntity)) {
                p.back.add(u);
                log("%s not in his seat any more: left out of the stick", u);
                return;
            }
            ParaOrder o = ParaBoarding.jumpOrder(level, t, en.getValue(), ship, p.snap, p.doorStation, t.owner() == null ? u : t.owner(), now);
            if (o == null) {
                p.back.add(u);
                log("%s could not get up for the door: stays seated", u);
                return;
            }
            p.up.add(u);
            t.setJumpAct(ParaJumpAct.STAND_UP);                                   // PA-3
            log("%s up for the door (%d/%d): %s", u, p.up.size(), p.n, o);
            return;
        }
    }

    /** GREEN: the first of the stick still to go, if he stands in the door on his carrier (PA-3 H1: IN_DOOR 6 t), goes. */
    static void jumpNext(ServerLevel level, ParaJumpPlan p, Object ship, long now) {
        for (UUID u : p.stick.keySet()) {
            if (!p.open(u)) continue;
            ParaOrder o = ParaBoarding.get(u);
            if (o == null || !o.jump || o.phase != ParaOrder.CARRIER || o.route == null || o.i < o.route.size() - 1 || o.along != 0) return;
            if (!(level.getEntity(u) instanceof ParatrooperEntity t) || !(t.getVehicle() instanceof ParaCarrierEntity c)) return;
            if (t.jumpAct() != ParaJumpAct.IN_DOOR || !ParaRallyRules.doorGo(now, t.jumpActSince())) return;
            jump(level, p, ship, t, o, c, now);
            return;
        }
    }

    /**
     * PA-3 (card 3.8 H1): every GREEN tick, the head of the stick standing in the door takes IN_DOOR from JUMP_GAP - DOOR_MIN
     * after the last jump (at once for the first), outside the jump gap's gate - so only the first waits the extra 6 ticks.
     */
    static void doorAhead(ServerLevel level, ParaJumpPlan p, long now) {
        for (UUID u : p.stick.keySet()) {
            if (!p.open(u)) continue;
            ParaOrder o = ParaBoarding.get(u);
            if (o == null || !o.jump || o.phase != ParaOrder.CARRIER || o.route == null || o.i < o.route.size() - 1 || o.along != 0) return;
            if (!(level.getEntity(u) instanceof ParatrooperEntity t) || !(t.getVehicle() instanceof ParaCarrierEntity)) return;
            if (t.jumpAct() != ParaJumpAct.IN_DOOR && ParaRallyRules.doorStand(now, p.lastJumpAt, ParaJumpRules.JUMP_GAP)) t.setJumpAct(ParaJumpAct.IN_DOOR);
            return;
        }
    }

    /**
     * H1: one jumper out of the door, all in this call. Pre-check (alive, pack worn), off his carrier, hooked at the door with
     * the sill (inside cell, shipyard feet) as his deck; hooked → speed zeroed (H2: PC-7 gives the plane's speed next tick) and
     * put on the outside cell's world point, carrier gone, order done; refused → back on his carrier at once, and after
     * {@link ParaJumpRules#HOOK_RETRY} refusals back to a seat.
     */
    static void jump(ServerLevel level, ParaJumpPlan p, Object ship, ParatrooperEntity t, ParaOrder o, ParaCarrierEntity c, long now) {
        p.lastJumpAt = now;
        StaticLineCableBlockEntity cable = ExistingBlockEntities.get(level, p.cable) instanceof StaticLineCableBlockEntity be ? be : null;
        Vec3 out = outside(p, ship);
        if (cable == null || out == null) return;                            // bad() holds the plan next tick
        if (!t.isAlive() || !ParachutePacks.worn(t)) {
            refused(level, p, ship, t, o, c, "para.radaraddon.jump.no_pack");
            return;
        }
        ShipRouteStep in = o.route.get(o.route.size() - 1);
        Vec3 sill = p.snap.yardFeet(in.x, in.y, in.z);
        t.stopRiding();
        if (!NpcParachutes.hookAtDoor(t, cable, sill)) {
            remount(level, t, c, ship, "hook refused");
            refused(level, p, ship, t, o, c, "para.radaraddon.jump.hook_failed");
            return;
        }
        t.setDeltaMovement(Vec3.ZERO);
        t.fallDistance = 0;
        Vec3 dir = ParaBoarding.world(ship, p.snap, p.doorStation[0] + 0.5, p.doorStation[1], p.doorStation[2] + 0.5);
        Vec3 from = ParaBoarding.world(ship, p.snap, in.x + 0.5, in.y, in.z + 0.5);
        if (dir != null && from != null) {
            float yaw = (float) Math.toDegrees(Math.atan2(-(dir.x - from.x), dir.z - from.z));
            t.setYRot(yaw);
            t.setYBodyRot(yaw);
            t.setYHeadRot(yaw);
        }
        out = clearOut(level, p, ship, t, in, out);
        t.teleportTo(out.x, out.y, out.z);
        c.discard();
        ParaBoarding.out(level, o);
        t.setParaState(ParatrooperEntity.IDLE);          // PA-3: saved as standing by - a reload mid-air / mid-gather never teleports
        t.setJumpAct(ParaJumpAct.NONE);
        p.jumped.add(t.getUUID());
        p.waitTicks = 0;
        JUMPED.put(t.getUUID(), now);
        JUMPED_DIM.put(t.getUUID(), level.dimension());
        ParaRally.jumped(level, p, t, ship, now);
        boolean ticking = level.isPositionEntityTicking(BlockPos.containing(out));
        log("%s out of the door (%d/%d): hooked at sill %s, put at (%.2f, %.2f, %.2f), sill %.1f over ground, plane %.1f m/s%s", t.getStringUUID(),
                p.jumped.size(), p.n, String.format(Locale.ROOT, "(%.2f, %.2f, %.2f)", sill.x, sill.y, sill.z), out.x, out.y, out.z,
                sillAboveGround(level, out), VsPhysics.linearVelocity(ship).length(),
                ticking ? "" : " - outside cell NOT entity-ticking (3.5: past SHIP_GRACE the plane's speed is not taken)");
    }

    /** A refusal at the door (H1 step 1 / 4): he is on his carrier in the door; the third one sends him back to a seat. */
    static void refused(ServerLevel level, ParaJumpPlan p, Object ship, ParatrooperEntity t, ParaOrder o, ParaCarrierEntity c, String key) {
        o.hookFails++;
        t.setJumpAct(ParaJumpAct.NONE);
        for (UUID owner : p.owners) ParaBoarding.tell(level, owner, key, t.getDisplayName(), o.hookFails, ParaJumpRules.HOOK_RETRY);
        log("%s refused at the door (%s) %d/%d, riding %s", t.getStringUUID(), key, o.hookFails, ParaJumpRules.HOOK_RETRY,
                t.getVehicle() == c ? "his carrier" : String.valueOf(t.getVehicle()));
        if (o.hookFails >= ParaJumpRules.HOOK_RETRY) seatNow(level, p, ship, t, o, c);
    }

    /**
     * One jumper back to a seat from the door (H1 step 4): his own seat, else the nearest free troop seat (seatBack) - set in it
     * at once: walking back down the aisle would meet the queue head-on. No seat: he stays on his carrier in the cabin (B1).
     */
    static void seatNow(ServerLevel level, ParaJumpPlan p, Object ship, ParatrooperEntity t, ParaOrder o, ParaCarrierEntity c) {
        long now = level.getGameTime();
        t.setJumpAct(ParaJumpAct.NONE);
        p.back.add(t.getUUID());
        t.stopRiding();
        boolean sat = CrewSeats.sit(level, o.seat, t);
        if (!sat) {
            if (!t.isPassenger()) remount(level, t, c, ship, "own seat refused");
            sat = t.getVehicle() == c && ParaBoarding.seatBack(level, ship, t, c, now);
        }
        if (sat) {
            c.discard();
            ParaBoarding.out(level, o);
            t.setParaState(ParatrooperEntity.FOLLOW);
            for (UUID owner : p.owners) ParaBoarding.tell(level, owner, "para.radaraddon.jump.back_one", t.getDisplayName());
            log("%s back in a seat from the door", t.getStringUUID());
            return;
        }
        if (!t.isPassenger()) remount(level, t, c, ship, "no seat");
        o.jump = false;
        o.stay = true;
        for (UUID owner : p.owners) ParaBoarding.tell(level, owner, "para.radaraddon.seat_taken_air", t.getDisplayName());
        log("%s: no free seat - stays on his carrier in the door until the plane is down", t.getStringUUID());
    }

    /**
     * Back on his carrier after leaving it in this call (code review 8.3 L3). Refused (should not happen: the carrier takes one
     * rider and he just left it): said in the log, and in flight his pack is opened rather than letting him fall.
     */
    static void remount(ServerLevel level, ParatrooperEntity t, ParaCarrierEntity c, Object ship, String why) {
        t.setJumpAct(ParaJumpAct.NONE);
        if (t.startRiding(c, true)) return;
        log("%s could not get back on carrier %s (%s) - at (%.1f, %.1f, %.1f)%s", t.getStringUUID(), c.getStringUUID(), why, t.getX(), t.getY(), t.getZ(),
                inFlight(level, ship) ? ", in flight: pack opened" : "");
        if (inFlight(level, ship)) pullNow(t);
    }

    /** BACK (3.2-6): the drop is off; everyone up walks back to his seat (kept for him), else stays on his carrier. */
    static void toBack(ServerLevel level, ParaJumpPlan p, Object ship, String why, long now) {
        NpcParachutes.greenLight(level, p.cable, false);
        int k = 0;
        for (UUID u : p.stick.keySet()) {
            if (!p.open(u)) continue;
            ParaOrder o = ParaBoarding.get(u);
            if (o == null || !o.jump) continue;
            Entity e = level.getEntity(u);
            if (e instanceof ParatrooperEntity t0) t0.setJumpAct(ParaJumpAct.NONE);
            if (e instanceof ParatrooperEntity t && turnBack(level, t, o, ship)) {
                k++;
            } else {
                o.jump = false;
                o.stay = true;
            }
            p.back.add(u);
        }
        enter(p, ParaJumpPlan.BACK, now);
        tellAll(level, p, "para.radaraddon.jump.back", k, Component.translatable("para.radaraddon.jump.why." + why));
        log("ship %d BACK (%s): %d walking back to their seats; %s", p.shipId, why, k, p);
    }

    /**
     * A jump order (on its carrier) turns back to his seat, the reservation kept (M2): the route so far, walked backwards from
     * where the carrier is (mid-leg: the same leg the other way). The seat taken by then: sitDown re-routes him to another
     * free troop seat or he stays on the carrier (B1). False if there is nothing to turn.
     */
    public static boolean turnBack(ServerLevel level, ParatrooperEntity t, ParaOrder o, Object ship) {
        if (o.route == null || o.route.isEmpty() || o.phase != ParaOrder.CARRIER) return false;
        int last = Math.min(o.route.size() - 1, o.along > 0 ? o.i + 1 : o.i);
        List<ShipRouteStep> back = ParaBoarding.reversed(o.route.subList(0, last + 1));
        o.along = last > o.i ? 1 - o.along : 0;
        o.route = back;
        o.i = 0;
        o.exit = false;
        o.jump = false;
        o.back = true;
        o.waitSince = -1;
        long now = level.getGameTime();
        ParaBoarding.reserve(level, o.seat, o.trooper, now + CrewRules.RESERVATION_TICKS);
        o.lastRenew = now;
        log("%s turns back to seat %s: %s", t.getStringUUID(), o.seat.toShortString(), back);
        return true;
    }

    /** Nobody of the stick is still walking or to jump ({@code backing}: the ones never up count as settled). */
    static boolean settled(ParaJumpPlan p, boolean backing) {
        for (UUID u : p.stick.keySet()) {
            if (p.jumped.contains(u) || p.lost.contains(u)) continue;
            ParaOrder o = ParaBoarding.get(u);
            if (o != null && !o.stay) return false;
            if (!backing && !p.back.contains(u)) return false;
        }
        return true;
    }

    static void finish(@Nullable ServerLevel level, ParaJumpPlan p, String why) {
        if (level != null) {
            NpcParachutes.greenLight(level, p.cable, false);
            COOLDOWN.put(p.shipId, level.getGameTime() + COOLDOWN_TICKS);
            if (p.state != ParaJumpPlan.IDLE) {
                tellAll(level, p, "para.radaraddon.jump.done", p.jumped.size(), p.n);
                conserve(level, p);
            }
        }
        log("ship %d DONE (%s): %s", p.shipId, why, p);
        p.state = ParaJumpPlan.DONE;
        PLANS.remove(p.shipId);
        NOTICE.remove(p.shipId);
    }

    /**
     * H3 (3.2-7): out + seated + on a carrier + dead = n - logged, not asserted (the container driver asserts); anyone else
     * (on foot in the cabin, set down outside) is a breach.
     */
    static void conserve(ServerLevel level, ParaJumpPlan p) {
        // PA-3 (card 3.8 M1): exclusive groups by priority; on foot with the plane down (got off at a station) is the ground
        // group, not a breach (the PA-2 log's false alarm); on foot in the cabin in flight still is one
        Object ship = VsPhysics.loadedShipById(level, p.shipId);
        boolean flying = ship != null && inFlight(level, ship);
        int[] g = new int[ParaRallyRules.GROUPS];
        int x = 0, unloaded = 0;
        for (UUID u : p.stick.keySet()) {
            Entity e = level.getEntity(u);
            if (e == null) unloaded++;                                       // code review 8.4 L2: in the dead group, logged apart
            boolean dead = !(e instanceof ParatrooperEntity t0) || !t0.isAlive();
            ParatrooperEntity t = dead ? null : (ParatrooperEntity) e;
            boolean onGround = t != null && t.getVehicle() == null && t.onGround() && ParaRules.inWorld(t.getX(), t.getZ());
            int k = ParaRallyRules.group(dead, t != null && t.getVehicle() instanceof ParaCarrierEntity, t != null && t.getVehicle() instanceof CrewSeatEntity,
                    ParaRally.phaseOf(u) >= 0, p.jumped.contains(u) || JUMPED.containsKey(u), onGround);
            g[k]++;
            if (t != null && t.getVehicle() == null && !p.jumped.contains(u) && ParaRally.phaseOf(u) < 0 && (flying || !onGround)) x++;
        }
        String now = java.util.Arrays.toString(g) + "/" + x + "/" + unloaded;
        if (now.equals(p.counted) && x == 0) return;
        p.counted = now;
        log("ship %d conserve %s: dead %d (of them not loaded %d) + carrier %d + seated %d + gathering %d + jumped %d + air %d + ground %d = %d of %d%s", p.shipId,
                ParaJumpPlan.NAMES[p.state], g[0], unloaded, g[1], g[2], g[3], g[4], g[5], g[6], g[0] + g[1] + g[2] + g[3] + g[4] + g[5] + g[6], p.n,
                x == 0 ? "" : " - BREACH: " + x + " on foot in flight / off the ground outside");
    }

    // ------------------------------------------------------------------ jumpers in the air

    /** M5: out of the door and not landed yet (the follow goal leaves him alone). */
    public static boolean jumping(UUID id) {
        return JUMPED.containsKey(id);
    }

    /** ParachuteLandEvent (LANDED / CUT): he is down - FOLLOW again (gathering is PA-3). */
    public static void landed(ParachuteLandEvent e) {
        UUID u = e.jumperId != null ? e.jumperId : e.jumper == null ? null : e.jumper.getUUID();
        if (u == null || JUMPED.remove(u) == null) return;
        JUMPED_DIM.remove(u);
        // PA-3: no FOLLOW here - the gather (ParaRally.landed, called next by ParaEvents) decides follow / stand by
        log("%s %s at (%.1f, %.1f, %.1f), hurt %.1f%s", u, e.outcome == ParachuteEntity.LANDED ? "landed" : "cut away", e.at.x, e.at.y, e.at.z,
                e.damage, e.jumper == null ? "" : String.format(Locale.ROOT, ", %.0f hp", e.jumper.getHealth()));
    }

    /**
     * PA-3 K4, every tick (code review 8.4 H1: inside the tenth-tick pass LOOSE_TICKS = 3 meant 21-30 ticks, ~27 blocks of fall
     * in pa3-k4): a jumper out of the door, off the line, with no pack armed and no canopy (the cable went with the plane) -
     * pulled once he has been so for LOOSE_TICKS ticks in a row. Only the few JUMPED troopers are looked at.
     */
    static void tickLoose(MinecraftServer server) {
        if (JUMPED.isEmpty()) return;
        for (UUID u : JUMPED.keySet()) {
            ResourceKey<Level> dim = JUMPED_DIM.get(u);
            ServerLevel level = dim == null ? null : server.getLevel(dim);
            Entity e = level == null ? null : level.getEntity(u);
            if (!(e instanceof ParatrooperEntity lt) || !lt.isAlive()) {
                LOOSE.remove(u);
                continue;
            }
            boolean under = lt.getVehicle() instanceof ParachuteEntity, hooked = NpcParachutes.hooked(lt), armed = NpcParachutes.armed(lt);
            boolean loose = !under && !lt.onGround() && !lt.isInWater() && !hooked && !armed && !lt.isPassenger();
            int n = loose ? LOOSE.merge(u, 1, Integer::sum) : 0;
            if (!loose) LOOSE.remove(u);
            if (ParaJumpRules.pullLoose(under, lt.onGround(), lt.isInWater(), hooked, armed, n)) {
                LOOSE.remove(u);
                log("%s out of the door on no line and no pack armed for %d t (%.1f over the ground) - pulled", u, n, sillAboveGround(level, lt.position()));
                pullNow(lt);
            }
        }
    }

    /** Jumpers gone (dead, unloaded, left) or quiet for a minute with no canopy and no line: let go (every tenth tick). */
    static void tickJumped(MinecraftServer server) {
        for (Iterator<Map.Entry<UUID, Long>> it = JUMPED.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, Long> en = it.next();
            UUID u = en.getKey();
            ResourceKey<Level> dim = JUMPED_DIM.get(u);
            ServerLevel level = dim == null ? null : server.getLevel(dim);
            Entity e = level == null ? null : level.getEntity(u);
            String why = null;
            if (!(e instanceof ParatrooperEntity t) || !t.isAlive()) why = "gone / dead";
            else if (level.getGameTime() - en.getValue() > JUMPED_TIMEOUT && !(t.getVehicle() instanceof ParachuteEntity)
                    && !NpcParachutes.hooked(t) && !NpcParachutes.armed(t)) why = "no landing event in 60 s";
            if (why == null) continue;
            it.remove();
            JUMPED_DIM.remove(u);
            LOOSE.remove(u);
            log("%s let go (%s)", u, why);
        }
    }

    /** B1: a trooper put in the air (the plane vanished under him) opens his pack now - retried a few ticks if refused. */
    public static void pullNow(ParatrooperEntity t) {
        if (!ParachutePacks.worn(t) || !(t.level() instanceof ServerLevel level)) return;
        if (NpcParachutes.pull(t) != null) {
            log("%s canopy pulled (the plane is gone under him)", t.getStringUUID());
            ParaRally.pulled(level, t);                                          // PA-3 M1 / R4: he gathers too
            return;
        }
        PULL.put(t.getUUID(), level.getGameTime() + PULL_TRIES);
    }

    static void tickPulls(MinecraftServer server) {
        if (PULL.isEmpty()) return;
        for (Iterator<Map.Entry<UUID, Long>> it = PULL.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, Long> en = it.next();
            ParatrooperEntity t = null;
            long now = 0;
            for (ServerLevel l : server.getAllLevels()) {
                if (l.getEntity(en.getKey()) instanceof ParatrooperEntity f) {
                    t = f;
                    now = l.getGameTime();
                    break;
                }
            }
            if (t == null || !t.isAlive() || t.onGround() || t.isPassenger()) {
                it.remove();
                continue;
            }
            if (NpcParachutes.pull(t) != null) {
                log("%s canopy pulled (retry)", t.getStringUUID());
                if (t.level() instanceof ServerLevel tl) ParaRally.pulled(tl, t);
                it.remove();
            } else if (now > en.getValue()) {
                log("%s canopy could not be pulled", t.getStringUUID());
                it.remove();
            }
        }
    }

    // ------------------------------------------------------------------ notices / lifecycle

    static void tellAll(ServerLevel level, ParaJumpPlan p, String key, Object... args) {
        log("ship %d tells %s %s", p.shipId, key, java.util.Arrays.toString(args));
        for (UUID o : p.owners) ParaBoarding.tell(level, o, key, args);
    }

    /** Said once per plane until something else is said. */
    static void notice(ServerLevel level, long ship, Collection<UUID> owners, String key, Object... args) {
        if (key.equals(NOTICE.get(ship))) return;
        NOTICE.put(ship, key);
        log("ship %d tells %s %s", ship, key, java.util.Arrays.toString(args));
        for (UUID o : owners) ParaBoarding.tell(level, o, key, args);
    }

    /** A hold / no-green reason, said once each time it changes. */
    static void say(ServerLevel level, ParaJumpPlan p, String why) {
        if (why.equals(p.said)) return;
        p.said = why;
        tellAll(level, p, "para.radaraddon.jump.hold", Component.translatable("para.radaraddon.jump.why." + why));
    }

    /** The plan state of a ship (ParaJumpPlan.IDLE..DONE), -1 without one. */
    public static int stateOf(long shipId) {
        ParaJumpPlan p = PLANS.get(shipId);
        return p == null ? -1 : p.state;
    }

    /** {@code /radar_para status}: one line a plan. */
    public static List<String> describe() {
        List<String> out = new ArrayList<>();
        for (ParaJumpPlan p : PLANS.values()) out.add(p.toString());
        out.add("jumpers in the air " + JUMPED.size());
        return out;
    }

    public static void clear() {
        PLANS.clear();
        COOLDOWN.clear();
        NOTICE.clear();
        JUMPED.clear();
        JUMPED_DIM.clear();
        PULL.clear();
        LOOSE.clear();
    }
}
