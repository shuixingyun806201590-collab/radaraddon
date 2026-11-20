package com.yourname.radaraddon.para;

import com.yourname.radaraddon.crew.CrewRules;
import com.yourname.radaraddon.crew.CrewSeatBlockEntity;
import com.yourname.radaraddon.crew.CrewSeatEntity;
import com.yourname.radaraddon.crew.CrewSeats;
import com.yourname.radaraddon.hullwalk.ShipCells;
import com.yourname.radaraddon.hullwalk.ShipEntries;
import com.yourname.radaraddon.hullwalk.ShipEntry;
import com.yourname.radaraddon.hullwalk.ShipRoute;
import com.yourname.radaraddon.hullwalk.ShipRouteOptions;
import com.yourname.radaraddon.hullwalk.ShipRouteStep;
import com.yourname.radaraddon.hullwalk.mc.HullDoorOps;
import com.yourname.radaraddon.hullwalk.mc.HullSnapshot;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * PA-1 (card 3.1 / 3.2): paratroopers getting on / off a plane. {@code board}: pick the nearest plane with free troop seats,
 * one hull snapshot for the whole stick, entries with ground under their stations, seats reserved (P1 reservation) innermost
 * first (K7), routes planned at tick END ({@link ParaRules#ROUTES_PER_TICK} a tick, K6); the world leg is walked by
 * {@link ParaBoardGoal}; at the station a {@link ParaCarrierEntity} is spawned and carries the trooper along the route through
 * the cabin (doors opened, ladder climbed, one at a time through an entry and {@link ParaRules#CARRIER_GAP} apart, K7), each
 * next cell re-read before it is entered (K6); at the seat he sits ({@code CrewSeats.sit}). {@code unboard}: the reverse, off
 * at the station. Everything that ends an order goes through {@link #end} (released reservation, carrier gone, never left in
 * shipyard coordinates, K4). Server thread, memory only. Top-level.
 */
public final class ParaBoarding {
    private ParaBoarding() {}

    private static final Map<UUID, ParaOrder> ORDERS = new LinkedHashMap<>();
    private static final Set<Long> GONE = Collections.synchronizedSet(new HashSet<>());

    public static boolean has(UUID trooper) {
        return ORDERS.containsKey(trooper);
    }

    @Nullable
    public static ParaOrder get(UUID trooper) {
        return ORDERS.get(trooper);
    }

    public static int size() {
        return ORDERS.size();
    }

    static void log(String fmt, Object... a) {
        ParaCarrierTicker.log(fmt, a);
    }

    static void tell(ServerLevel level, UUID player, String key, Object... args) {
        ServerPlayer p = level.getServer().getPlayerList().getPlayer(player);
        if (p != null) p.displayClientMessage(Component.translatable(key, args), false);
    }

    // ------------------------------------------------------------------ board / unboard

    /** The player's own paratroopers near him that are free to take an order. */
    static List<ParatrooperEntity> mine(ServerLevel level, ServerPlayer p, double r) {
        Vec3 w = CrewSeats.worldPos(p);
        if (w == null || !ParaRules.inWorld(w.x, w.z)) return List.of();
        return level.getEntitiesOfClass(ParatrooperEntity.class, new AABB(w, w).inflate(r), e -> e.isAlive() && p.getUUID().equals(e.owner()));
    }

    /** Troop seats (shipyard) of a ship: loaded block entities only. */
    public static List<BlockPos> troopSeats(ServerLevel level, Object ship) {
        List<BlockPos> out = new ArrayList<>();
        AABB b = VsPhysics.localBounds(ship);
        if (b == null) return out;
        ExistingBlockEntities.forEachBox(level, (int) Math.floor(b.minX), (int) Math.floor(b.minY), (int) Math.floor(b.minZ),
                (int) Math.floor(b.maxX), (int) Math.floor(b.maxY), (int) Math.floor(b.maxZ), be -> {
                    if (be instanceof CrewSeatBlockEntity && level.getBlockState(be.getBlockPos()).getBlock() == ParaContent.TROOP_SEAT) out.add(be.getBlockPos().immutable());
                });
        return out;
    }

    public static boolean seatFree(ServerLevel level, BlockPos seat, long now, @Nullable UUID me) {
        CrewSeatEntity se = CrewSeats.seatEntityAt(level, seat);
        if (se != null && !se.getPassengers().isEmpty()) return false;
        BlockEntity be = ExistingBlockEntities.get(level, seat);
        if (!(be instanceof CrewSeatBlockEntity s)) return false;
        return s.reservedBy() == null || s.reservedUntil() <= now || s.reservedBy().equals(me);
    }

    static void reserve(ServerLevel level, BlockPos seat, UUID who, long until) {
        if (ExistingBlockEntities.get(level, seat) instanceof CrewSeatBlockEntity s) s.reserve(who, until);
    }

    /**
     * Code review 8.7 R1: free {@code seat} only if {@code who} holds it (never someone else's - a crew member or another
     * stick). Called whether or not the order is still in the table (the old guard looked the holder up in ORDERS, so every
     * path that removed the order first kept the seat for the full 600 t).
     */
    static void release(ServerLevel level, BlockPos seat, UUID who) {
        if (ExistingBlockEntities.get(level, seat) instanceof CrewSeatBlockEntity s && who.equals(s.reservedBy())) s.reserve(null, 0);
    }

    /** Outside stations (snapshot-local feet cells) with ground under them in the world (within one cell). */
    static List<int[]> stations(ServerLevel level, Object ship, HullSnapshot snap) {
        List<int[]> out = new ArrayList<>();
        for (ShipEntry en : ShipEntries.find(snap.cells)) {
            int[] s = en.station();
            Vec3 w = world(ship, snap, s[0] + 0.5, s[1], s[2] + 0.5);
            if (w == null || !ParaRules.inWorld(w.x, w.z)) continue;
            Vec3 g = CrewSeats.stand(level, w.x, w.y, w.z);
            boolean ok = g != null && ParaRules.stationGround(w.y, g.y);
            if (ok) out.add(s);
            log("entry (%d,%d,%d) station (%d,%d,%d) world (%.1f, %.1f, %.1f) ground %s: %s", en.x, en.y, en.z, s[0], s[1], s[2], w.x, w.y, w.z,
                    g == null ? "none" : String.format(java.util.Locale.ROOT, "%.1f", g.y), ok ? "ok" : "no");
        }
        return out;
    }

    @Nullable
    static Vec3 world(Object ship, HullSnapshot snap, double lx, double ly, double lz) {
        return VsPhysics.pointToWorld(ship, new Vec3(snap.origin.getX() + lx, snap.origin.getY() + ly, snap.origin.getZ() + lz), false);
    }

    static int[] local(HullSnapshot snap, BlockPos p) {
        return new int[]{p.getX() - snap.origin.getX(), p.getY() - snap.origin.getY(), p.getZ() - snap.origin.getZ()};
    }

    /** {@code /radar_para board}: returns how many were sent. */
    public static int board(ServerLevel level, ServerPlayer p) {
        long now = level.getGameTime();
        Vec3 me = CrewSeats.worldPos(p);
        if (me == null) return 0;
        List<ParatrooperEntity> troops = new ArrayList<>();
        for (ParatrooperEntity e : mine(level, p, 48)) if (!e.isPassenger() && !has(e.getUUID())) troops.add(e);
        if (troops.isEmpty()) {
            tell(level, p.getUUID(), "para.radaraddon.none_free");
            return 0;
        }
        // the nearest plane with free troop seats
        Object best = null;
        List<BlockPos> bestSeats = null;
        double bestD = Double.POSITIVE_INFINITY;
        for (Object ship : VsPhysics.allShips(level)) {
            AABB wb = VsPhysics.worldBounds(ship);
            if (wb == null) continue;
            double d = Math.sqrt(wb.distanceToSqr(me));
            if (d > ParaRules.BOARD_RADIUS || d >= bestD) continue;
            List<BlockPos> free = new ArrayList<>();
            for (BlockPos s : troopSeats(level, ship)) if (seatFree(level, s, now, null)) free.add(s);
            if (free.isEmpty()) continue;
            best = ship;
            bestSeats = free;
            bestD = d;
        }
        if (best == null) {
            tell(level, p.getUUID(), "para.radaraddon.no_plane");
            return 0;
        }
        HullSnapshot snap = HullSnapshot.take(level, best);
        if (snap == null) {
            tell(level, p.getUUID(), "para.radaraddon.no_snapshot");
            return 0;
        }
        List<int[]> st = stations(level, best, snap);
        if (st.isEmpty()) {
            tell(level, p.getUUID(), "para.radaraddon.no_entry");
            return 0;
        }
        // innermost first (K7): the seat farthest from every station gets the trooper nearest the plane
        final List<int[]> stf = st;
        bestSeats.sort(Comparator.comparingDouble((BlockPos s) -> {
            int[] l = local(snap, s);
            double m = Double.POSITIVE_INFINITY;
            for (int[] q : stf) m = Math.min(m, Math.abs(l[0] - q[0]) + Math.abs(l[1] - q[1]) + Math.abs(l[2] - q[2]));
            return m;
        }).reversed());
        // nearest the entry first (K7 "the trooper nearest the plane"; user 11-18: sorted by the distance to the player, who
        // stood behind the stick, the first in the queue was the one farthest from the door and walked through the others)
        List<Vec3> doors = new ArrayList<>();
        for (int[] s : st) doors.add(world(best, snap, s[0] + 0.5, s[1], s[2] + 0.5));
        troops.sort(Comparator.comparingDouble(e -> {
            double m = Double.POSITIVE_INFINITY;
            for (Vec3 d : doors) if (d != null) m = Math.min(m, Math.hypot(d.x - e.getX(), d.z - e.getZ()));
            return Double.isFinite(m) ? m : e.position().distanceTo(me);
        }));
        int n = 0;
        long id = VsPhysics.shipId(best);
        for (int k = 0; k < troops.size() && k < bestSeats.size(); k++) {
            ParatrooperEntity t = troops.get(k);
            BlockPos seat = bestSeats.get(k);
            ParaOrder o = new ParaOrder(t.getUUID(), p.getUUID(), level.dimension(), id, snap, false, seat, local(snap, seat), new ArrayList<>(st), now);
            reserve(level, seat, t.getUUID(), now + CrewRules.RESERVATION_TICKS);
            ORDERS.put(t.getUUID(), o);
            t.getNavigation().stop();
            n++;
        }
        int left = troops.size() - n;
        log("board by %s: ship %d, %d free troop seats, %d stations, %d sent, %d without a seat", p.getGameProfile().getName(), id, bestSeats.size(), st.size(), n, left);
        tell(level, p.getUUID(), "para.radaraddon.boarding", n, left);
        return n;
    }

    /** {@code /radar_para unboard}: the player's seated paratroopers get off along the cabin route. */
    public static int unboard(ServerLevel level, ServerPlayer p) {
        long now = level.getGameTime();
        int n = 0;
        Map<Long, HullSnapshot> snaps = new java.util.HashMap<>();
        for (ParatrooperEntity t : mine(level, p, 96)) {
            if (!(t.getVehicle() instanceof CrewSeatEntity se) || se.seatPos() == null || has(t.getUUID())) continue;
            BlockPos seat = se.seatPos();
            Object ship = VsPhysics.shipAt(level, seat);
            if (ship == null) continue;
            // PA-2 code review 8.3 M1: moving or hovering (a sill > 3 over the ground) - nobody gets off; jumping is PA-2's
            if (ParaJumps.inFlight(level, ship)) {
                tell(level, p.getUUID(), VsPhysics.linearVelocity(ship).length() > ParaRules.MAX_BOARD_SPEED ? "para.radaraddon.moving" : "para.radaraddon.in_air");
                return n;
            }
            long id = VsPhysics.shipId(ship);
            HullSnapshot snap = snaps.computeIfAbsent(id, k -> HullSnapshot.take(level, ship));
            if (snap == null) continue;
            List<int[]> st = stations(level, ship, snap);
            if (st.isEmpty()) {
                tell(level, p.getUUID(), "para.radaraddon.no_entry");
                return n;
            }
            ParaOrder o = new ParaOrder(t.getUUID(), p.getUUID(), level.dimension(), id, snap, true, seat, local(snap, seat), st, now);
            ORDERS.put(t.getUUID(), o);
            n++;
        }
        log("unboard by %s: %d leaving", p.getGameProfile().getName(), n);
        return n;
    }

    // ------------------------------------------------------------------ driving (server tick END)

    public static void tickEnd(MinecraftServer server) {
        int budget = 0;
        Set<Long> gone;
        synchronized (GONE) {
            gone = new HashSet<>(GONE);
            GONE.clear();
        }
        for (ParaOrder o : new ArrayList<>(ORDERS.values())) {
            ServerLevel level = server.getLevel(o.dim);
            Entity e = level == null ? null : level.getEntity(o.trooper);
            if (!(e instanceof ParatrooperEntity t) || !t.isAlive()) {
                // dead / unloaded: only the bookkeeping (an unloaded trooper on a carrier is saved with it - N1)
                if (level != null) release(level, o.seat, o.trooper);
                ORDERS.remove(o.trooper);
                continue;
            }
            Object ship = gone.contains(o.shipId) ? null : VsPhysics.loadedShipById(level, o.shipId);
            if (ship == null) {
                end(level, t, o, null, "the plane is gone");
                continue;
            }
            ServerPlayer owner = server.getPlayerList().getPlayer(o.owner);
            // a stay / jump order does not depend on its owner being here (PA-2: the drop and the cabin safety run on)
            if ((owner == null || owner.level() != level) && !o.stay && !o.jump && !o.back) {
                end(level, t, o, ship, "owner offline / away");
                continue;
            }
            long now = level.getGameTime();
            if ((!o.exit || o.jump) && now - o.lastRenew >= ParaRules.RESERVE_RENEW_TICKS) {
                reserve(level, o.seat, o.trooper, now + CrewRules.RESERVATION_TICKS);
                o.lastRenew = now;
            }
            switch (o.phase) {
                case ParaOrder.PLAN -> {
                    if (budget >= ParaRules.ROUTES_PER_TICK) continue;
                    if (o.exit && carrierNear(level, o.snap.yardFeet(o.seatL[0], o.seatL[1], o.seatL[2]))) continue;   // K7: stand up one by one
                    budget++;
                    plan(level, t, o, ship);
                }
                case ParaOrder.WORLD -> world(level, t, o, ship, now);
                case ParaOrder.CARRIER -> carry(level, t, o, ship, now);
                default -> { }
            }
        }
    }

    static void plan(ServerLevel level, ParatrooperEntity t, ParaOrder o, Object ship) {
        ShipCells c = o.snap.cells;
        List<ShipRouteStep> r;
        // leaving = the way in, walked backwards (container run 11-17: a forward search from the upper deck finds no step down
        // into the ladder-top hatch cell; the boarding search is the one PA-1 proves, and its reverse is always walkable)
        r = ShipRoute.search(c, o.stations, null, ShipRoute.seatGoal(o.seatL), ParaRules.ROUTE_NODES, ShipRouteOptions.PARA);
        if (o.exit && r != null) r = reversed(r);
        if (o.jump && r != null && r.size() >= 3) r = new ArrayList<>(r.subList(0, r.size() - 1));   // PA-2: stop inside the door
        if (r == null || r.size() < 2) {
            end(level, t, o, ship, null);
            tell(level, o.owner, "para.radaraddon.no_route", t.getDisplayName());
            log("%s: no cabin route %s seat %s", t.getStringUUID(), o.exit ? "from" : "to", o.seat.toShortString());
            return;
        }
        o.route = r;
        log("%s route %s seat %s: %s", t.getStringUUID(), o.exit ? "out from" : "in to", o.seat.toShortString(), r);
        if (o.exit) startCarrier(level, t, o, ship, level.getGameTime());
        else o.phase = ParaOrder.WORLD;
    }

    /** The route walked backwards: each move becomes its opposite (up <-> down); doors are opened on entering any door cell. */
    static List<ShipRouteStep> reversed(List<ShipRouteStep> r) {
        List<ShipRouteStep> out = new ArrayList<>(r.size());
        for (int k = r.size() - 1; k >= 0; k--) {
            ShipRouteStep s = r.get(k);
            int act = k == r.size() - 1 ? ShipRoute.WALK : opposite(r.get(k + 1).action);
            out.add(new ShipRouteStep(s.x, s.y, s.z, act, false));
        }
        return out;
    }

    static int opposite(int a) {
        return switch (a) {
            case ShipRoute.STEP_UP -> ShipRoute.STEP_DOWN;
            case ShipRoute.STEP_DOWN -> ShipRoute.STEP_UP;
            case ShipRoute.CLIMB_UP -> ShipRoute.CLIMB_DOWN;
            case ShipRoute.CLIMB_DOWN -> ShipRoute.CLIMB_UP;
            case ShipRoute.VAULT -> ShipRoute.DROP;
            case ShipRoute.DROP -> ShipRoute.VAULT;
            case ShipRoute.HATCH_UP -> ShipRoute.HATCH_DOWN;
            case ShipRoute.HATCH_DOWN -> ShipRoute.HATCH_UP;
            default -> a;
        };
    }

    static boolean carrierNear(ServerLevel level, Vec3 yardFeet) {
        for (ParaCarrierEntity c : ParaCarrierTicker.all())
            if (c.level() == level && !c.isRemoved() && c.position().distanceTo(yardFeet) < ParaRules.CARRIER_GAP) return true;
        return false;
    }

    /** World point of this order's station (feet), or null. */
    @Nullable
    static Vec3 stationWorld(ParaOrder o, Object ship) {
        int[] s = o.station();
        return s == null ? null : world(ship, o.snap, s[0] + 0.5, s[1], s[2] + 0.5);
    }

    /** Where the walking trooper should go now: his queue point (K7), the station when he is next. */
    @Nullable
    public static Vec3 walkTarget(ServerLevel level, ParaOrder o) {
        Object ship = VsPhysics.loadedShipById(level, o.shipId);
        if (ship == null || o.route == null) return null;
        int[] s = o.station();
        ShipRouteStep in = o.route.get(1);
        int dx = Integer.signum(s[0] - in.x), dz = Integer.signum(s[2] - in.z);
        double k = o.queue * ParaRules.QUEUE_STEP;
        return world(ship, o.snap, s[0] + 0.5 + dx * k, s[1], s[2] + 0.5 + dz * k);
    }

    @Nullable
    public static AABB shipBox(ServerLevel level, ParaOrder o) {
        Object ship = VsPhysics.loadedShipById(level, o.shipId);
        return ship == null ? null : VsPhysics.worldBounds(ship);
    }

    static void world(ServerLevel level, ParatrooperEntity t, ParaOrder o, Object ship, long now) {
        // queue (K7): ahead of me = orders at the same station still walking / waiting that were sent earlier, or a carrier on its first cells
        int[] st = o.station();
        boolean entryBusy = false;
        List<Long> before = new ArrayList<>();
        // single file (user 11-18): stand while any walker ahead of him at this entry (a lower order number) is within
        // FILE_GAP - the ones ahead never wait for the ones behind, so nobody waits in a circle
        double nearest = Double.NaN;
        ParatrooperEntity near = null;
        for (ParaOrder other : ORDERS.values()) {
            if (other == o || other.shipId != o.shipId || other.route == null || other.phase != ParaOrder.WORLD) continue;
            int[] os = other.station();
            if (os == null || os[0] != st[0] || os[1] != st[1] || os[2] != st[2]) continue;
            before.add(other.seq);
            if (other.seq > o.seq || !(level.getEntity(other.trooper) instanceof ParatrooperEntity p) || p.isPassenger()) continue;
            double d = Math.hypot(p.getX() - t.getX(), p.getZ() - t.getZ());
            if (Double.isNaN(nearest) || d < nearest) {
                nearest = d;
                near = p;
            }
        }
        long[] b = new long[before.size()];
        for (int k = 0; k < b.length; k++) b[k] = before.get(k);
        int q = ParaRules.queuePlace(b, o.seq);
        o.queue = q;
        o.ahead = near == null ? null : near.getUUID();
        o.fileHold = ParaRules.fileHold(nearest);
        // K7: the station itself must be clear of carriers (any order, in or out) by the carrier gap
        if (carrierNear(level, o.snap.yardFeet(st[0], st[1], st[2]))) entryBusy = true;
        boolean moving = VsPhysics.linearVelocity(ship).length() > ParaRules.MAX_BOARD_SPEED;
        if (ParaRules.countsStill(moving, o.fileHold, q)) o.stillTicks++;    // K9 / 8.5 N4: waiting for the plane or in line does not count
        if (ParaRules.worldLegTimedOut(o.stillTicks)) {
            end(level, t, o, ship, null);
            tell(level, o.owner, "para.radaraddon.too_far", t.getDisplayName());
            return;
        }
        Vec3 sw = stationWorld(o, ship);
        if (sw == null || moving || q > 0 || entryBusy) return;
        Vec3 me = t.position();
        if (Math.hypot(sw.x - me.x, sw.z - me.z) <= ParaRules.ARRIVE && Math.abs(sw.y - me.y) <= ParaRules.STATION_DROP + 0.4) startCarrier(level, t, o, ship, now);
    }

    /** On the carrier at the route's first cell (the station boarding, the seat leaving). */
    static void startCarrier(ServerLevel level, ParatrooperEntity t, ParaOrder o, Object ship, long now) {
        ShipRouteStep a = o.route.get(0);
        ParaCarrierEntity c = ParaContent.CARRIER.create(level);
        if (c == null) {
            end(level, t, o, ship, "no carrier");
            return;
        }
        Vec3 at = o.snap.yardFeet(a.x, a.y, a.z);
        c.moveTo(at.x, at.y, at.z, t.getYRot(), 0);
        Vec3 here = CrewSeats.worldPos(t);
        if (here != null && ParaRules.inWorld(here.x, here.z)) o.lastWorld = here;
        c.rememberWorld(o.lastWorld);                                          // K4 from the first tick (container: ship deleted on tick 1)
        level.addFreshEntity(c);
        if (t.isPassenger()) t.stopRiding();
        t.getNavigation().stop();
        if (!t.startRiding(c, true)) {
            c.discard();
            end(level, t, o, ship, "could not get on the carrier");
            return;
        }
        if (o.exit && !o.jump) release(level, o.seat, o.trooper);       // PA-2 M2: a jumper keeps his seat until he is out
        ParaCarrierTicker.move(c, at, ParaCarrierEntity.ACT_STAND, now);
        o.carrier = c.getUUID();
        o.onCarrierAt = now;
        o.phase = ParaOrder.CARRIER;
        o.i = 0;
        o.along = 0;
        log("%s on carrier %s at %s (%s)", t.getStringUUID(), c.getStringUUID(), a, o.exit ? "leaving" : "boarding");
    }

    /** PA-3 (card 3.1, 3.8 M3): a jumper whose carrier stands in the cabin hooks up - once STAND_UP has played out. */
    static void hookUp(ParatrooperEntity t, long now) {
        if (ParaRallyRules.mayHookUp(t.jumpAct(), now, t.jumpActSince())) t.setJumpAct(ParaJumpAct.HOOK_UP);
    }

    static void carry(ServerLevel level, ParatrooperEntity t, ParaOrder o, Object ship, long now) {
        if (!(t.getVehicle() instanceof ParaCarrierEntity c) || !c.getUUID().equals(o.carrier)) {
            end(level, t, o, ship, "fell off the carrier");
            return;
        }
        // K4 (container k4low 11-18): his last world point every tick he rides, not only while the carrier moves along the
        // route - a jumper waiting in the door queue stands still in the cabin while the plane flies on (his point was 253
        // blocks behind when the plane was deleted: set down out of the simulated area, frozen there 43 ticks)
        Vec3 lw0 = VsPhysics.pointToWorld(ship, c.position(), false);
        if (lw0 != null && ParaRules.inWorld(lw0.x, lw0.z)) {
            o.lastWorld = lw0;
            c.rememberWorld(lw0);
        }
        List<ShipRouteStep> r = o.route;
        // PA-2 B1: a stay order holds him in the cabin until the plane is down, then the usual ending (off at the station)
        if (o.stay) {
            ParaCarrierTicker.move(c, c.position(), ParaCarrierEntity.ACT_STAND, now);
            if (!ParaJumps.inFlight(level, ship)) end(level, t, o, ship, "the plane is down");
            return;
        }
        // PA-2: a jumper waits on his carrier inside the door (ParaJumps takes him out)
        if (o.jump && o.i >= r.size() - 1) {
            ParaCarrierTicker.move(c, c.position(), ParaCarrierEntity.ACT_STAND, now);
            hookUp(t, now);
            return;
        }
        // PA-1 re-review L4 / PA-2 code review 8.3 M1: getting off while the plane flies (moving, or hovering over 3 blocks up)
        // waits inside the door, not on the outside station
        if (o.exit && !o.jump && o.i == r.size() - 2 && o.along == 0 && ParaJumps.inFlight(level, ship)) {
            if (o.waitSince < 0) {
                o.waitSince = now;
                log("%s inside the door but the plane is in flight (%.1f m/s): waiting on the carrier", t.getStringUUID(), VsPhysics.linearVelocity(ship).length());
            }
            ParaCarrierTicker.move(c, c.position(), ParaCarrierEntity.ACT_STAND, now);
            return;
        }
        // boarding: standing in the cell before the seat -> sit; leaving: at the station -> off
        if (!o.exit && o.i >= r.size() - 2) {
            sitDown(level, t, o, c, ship);
            return;
        }
        if (o.exit && o.i >= r.size() - 1) {
            // code review 8.7 R2 / TK-019 invariant 3 / PA-2 code review 8.3 M1: the plane started moving or lifted off while he
            // walked out -> wait on the carrier (never off into the air)
            if (ParaJumps.inFlight(level, ship)) {
                if (o.waitSince < 0) {
                    o.waitSince = now;
                    log("%s at the station but the plane is in flight (%.1f m/s): waiting on the carrier", t.getStringUUID(), VsPhysics.linearVelocity(ship).length());
                }
                ParaCarrierTicker.move(c, c.position(), ParaCarrierEntity.ACT_STAND, now);
                return;
            }
            o.waitSince = -1;
            t.stopRiding();                                                  // K4: lands at the carrier's world point (the station)
            Vec3 g = CrewSeats.stand(level, t.getX(), t.getY(), t.getZ());   // 8.7 L1: on the ground, not into a block / in the air
            if (g != null && Math.abs(g.y - t.getY()) <= ParaRules.STATION_DROP + 0.5) t.teleportTo(g.x, g.y, g.z);
            c.discard();
            ORDERS.remove(o.trooper);
            t.setParaState(ParatrooperEntity.FOLLOW);
            log("%s off the plane at (%.1f, %.1f, %.1f)", t.getStringUUID(), t.getX(), t.getY(), t.getZ());
            return;
        }
        ShipRouteStep a = r.get(o.i), b = r.get(o.i + 1);
        if (o.along == 0) {
            // K6: re-read the cells about to be entered (seat cell excepted: it is the goal)
            boolean seatNext = !o.exit && o.i + 1 == r.size() - 1;
            if (!seatNext) for (int dy = 0; dy <= 1; dy++) {
                char ch = o.snap.reread(level, b.x, b.y + dy, b.z);
                if (ch == ShipCells.SOLID || ch == ShipCells.HALF || ch == ShipCells.SEAT && !o.exit) {
                    log("%s route blocked at (%d,%d,%d)", t.getStringUUID(), b.x, b.y + dy, b.z);
                    boolean air = ParaJumps.inFlight(level, ship);
                    end(level, t, o, ship, null);
                    tell(level, o.owner, air ? "para.radaraddon.blocked_air" : "para.radaraddon.blocked", t.getDisplayName(), o.i + 1);
                    return;
                }
            }
            // K7: keep the gap to the carrier ahead (bounded wait: two carriers meeting head-on never lock up)
            double gap = gapAhead(o, c);
            if (!ParaRules.mayAdvance(gap)) {
                if (o.waitSince < 0) o.waitSince = now;
                // a jumper queued for the door waits as long as it takes (the queue only goes one way; PA-2 3.2-2)
                if (now - o.waitSince < ParaRules.GAP_WAIT_MAX || o.jump) {
                    ParaCarrierTicker.move(c, c.position(), ParaCarrierEntity.ACT_STAND, now);
                    if (o.jump) hookUp(t, now);
                    return;
                }
                log("%s waited %d t for the carrier ahead (gap %.2f): going on (head-on guard)", t.getStringUUID(), now - o.waitSince, gap);
            }
            o.waitSince = -1;
            for (int dy = 0; dy <= 1; dy++) {
                char ch = o.snap.cells.at(b.x, b.y + dy, b.z);
                if (ch == ShipCells.DOOR || ch == ShipCells.TRAPDOOR) {
                    BlockPos dp = o.snap.yard(b.x, b.y + dy, b.z);
                    if (HullDoorOps.set(level, dp, true)) log("%s opened %s", t.getStringUUID(), dp.toShortString());
                }
            }
        }
        o.along = Math.min(1, o.along + ParaRules.speedFor(b.action));
        double fx = a.x + (b.x - a.x) * o.along, fy = a.y + (b.y - a.y) * o.along, fz = a.z + (b.z - a.z) * o.along;
        byte act = b.action == ShipRoute.CLIMB_UP || b.action == ShipRoute.CLIMB_DOWN ? ParaCarrierEntity.ACT_CLIMB : ParaCarrierEntity.ACT_WALK;
        Vec3 yf = o.snap.yardFeet(fx, fy, fz);
        ParaCarrierTicker.move(c, yf, act, now);
        Vec3 lw = VsPhysics.pointToWorld(ship, yf, false);
        if (lw != null && ParaRules.inWorld(lw.x, lw.z)) o.lastWorld = lw;
        if (b.x != a.x || b.z != a.z) {
            Vec3 p0 = world(ship, o.snap, a.x + 0.5, a.y, a.z + 0.5), p1 = world(ship, o.snap, b.x + 0.5, a.y, b.z + 0.5);
            if (p0 != null && p1 != null) {
                float yaw = (float) Math.toDegrees(Math.atan2(-(p1.x - p0.x), p1.z - p0.z));
                t.setYRot(yaw);
                t.setYBodyRot(yaw);
                t.setYHeadRot(yaw);
            }
        }
        if (o.along >= 1) {
            o.i++;
            o.along = 0;
        }
    }

    /**
     * K7: distance from the cell I am about to enter to the nearest other carrier on this ship that is nearer to that cell than
     * I am (ahead of me), NaN if none. Measured at the target cell, not at me (container run 11-17: checked at me, a carrier
     * moved one cell up to a waiting one and stood 1.15 from it).
     */
    static double gapAhead(ParaOrder o, ParaCarrierEntity mine) {
        double best = Double.NaN;
        if (!(mine.level() instanceof ServerLevel l)) return best;
        ShipRouteStep nx = o.route.get(o.i + 1);
        Vec3 next = o.snap.yardFeet(nx.x, nx.y, nx.z);
        double meToNext = mine.position().distanceTo(next);
        for (ParaOrder other : ORDERS.values()) {
            if (other == o || other.shipId != o.shipId || other.phase != ParaOrder.CARRIER || other.carrier == null) continue;
            // PA-2 code review 8.3 L2: a jumper does not queue behind one who stays on his carrier in the cabin (no seat for him)
            if (o.jump && other.stay) continue;
            if (!(l.getEntity(other.carrier) instanceof ParaCarrierEntity oc)) continue;
            double d = oc.position().distanceTo(next);
            // ahead = clearly nearer my next cell; or about as near and leading (its own next cell takes it away from mine); about
            // as near and coming the same way (two routes meeting) -> whoever got on first goes first
            boolean leading = false;
            double dTarget = Double.POSITIVE_INFINITY;
            if (other.route != null && other.i + 1 < other.route.size()) {
                ShipRouteStep on = other.route.get(other.i + 1);
                dTarget = o.snap.yardFeet(on.x, on.y, on.z).distanceTo(next);
                leading = dTarget > d + 0.05;
            }
            // a carrier already stepping (along > 0) owns the cell it is stepping into: two routes merging must not both start
            // towards the same spot (container run 11-17: both started at once and met 1.00 apart)
            boolean committed = other.along > 0 && dTarget < ParaRules.CARRIER_GAP;
            if (committed) d = Math.min(d, dTarget);
            boolean ahead = committed || d < meToNext - 0.05 || d < meToNext + 0.5 && (leading || first(other, o));
            if (!ahead) continue;
            if (Double.isNaN(best) || d < best) best = d;
        }
        return best;
    }

    static boolean first(ParaOrder a, ParaOrder b) {
        return a.onCarrierAt != b.onCarrierAt ? a.onCarrierAt < b.onCarrierAt : a.trooper.compareTo(b.trooper) < 0;
    }

    static void sitDown(ServerLevel level, ParatrooperEntity t, ParaOrder o, ParaCarrierEntity c, Object ship) {
        t.stopRiding();
        boolean sat = CrewSeats.sit(level, o.seat, t);
        if (sat) {
            c.discard();
            release(level, o.seat, o.trooper);
            ORDERS.remove(o.trooper);
            log("%s seated at %s after %.1f s", t.getStringUUID(), o.seat.toShortString(), (level.getGameTime() - o.started) / 20.0);
            return;
        }
        // K3 / acceptance 12: the seat was taken -> another free troop seat of this plane from here, else off with a notice
        t.startRiding(c, true);
        long now = level.getGameTime();
        ShipRouteStep here = o.route.get(o.i);
        for (BlockPos s : troopSeats(level, ship)) {
            if (s.equals(o.seat) || !seatFree(level, s, now, o.trooper)) continue;
            List<int[]> from = new ArrayList<>();
            from.add(new int[]{here.x, here.y, here.z});
            int[] sl = local(o.snap, s);
            List<ShipRouteStep> r = ShipRoute.search(o.snap.cells, from, null, ShipRoute.seatGoal(sl), ParaRules.ROUTE_NODES, ShipRouteOptions.PARA);
            if (r == null || r.size() < 2) continue;
            release(level, o.seat, o.trooper);
            o.seat = s;
            o.seatL = sl;
            o.route = r;
            o.i = 0;
            o.along = 0;
            reserve(level, s, o.trooper, now + CrewRules.RESERVATION_TICKS);
            log("%s seat taken: re-routed to %s: %s", t.getStringUUID(), s.toShortString(), r);
            return;
        }
        boolean air = ParaJumps.inFlight(level, ship);
        end(level, t, o, ship, null);
        tell(level, o.owner, air ? "para.radaraddon.seat_taken_air" : "para.radaraddon.seat_taken", t.getDisplayName());
    }

    /**
     * The one way an order ends (3.2-6): reservation released, carrier gone, the trooper never left in shipyard coordinates
     * (K4): the plane still there → off at his station (or the nearest entry's), else at the carrier's last world point.
     */
    static void end(ServerLevel level, ParatrooperEntity t, ParaOrder o, @Nullable Object ship, @Nullable String why) {
        // PA-2 review 8.1 B1: in flight nobody is set down outside the cabin - he stays on his carrier in the cabin (a stay
        // order, ended the usual way once the plane is down) or, a jumper, walks back to a seat
        if (ship != null && t.getVehicle() instanceof ParaCarrierEntity && ParaJumps.inFlight(level, ship)) {
            if (o.jump && ParaJumps.turnBack(level, t, o, ship)) return;
            if (!o.stay) {
                o.stay = true;
                o.jump = false;
                log("%s in flight (%s): stays on his carrier in the cabin until the plane is down", t.getStringUUID(), why == null ? "order ended" : why);
            }
            return;
        }
        // PA-2: a jump / stay / turned-back order's route starts or ends in the cabin, not at an outside station - on the ground
        // he is set down at the nearest entry's station
        if (ship != null && (o.jump || o.stay || o.back) && t.getVehicle() instanceof ParaCarrierEntity c0 && toStation(level, ship, t, c0)) {
            ORDERS.remove(o.trooper);
            release(level, o.seat, o.trooper);
            c0.discard();
            t.setParaState(ParatrooperEntity.FOLLOW);
            log("%s order ended%s: off at the nearest station: %s", t.getStringUUID(), why == null ? "" : " (" + why + ")", o);
            return;
        }
        ORDERS.remove(o.trooper);
        release(level, o.seat, o.trooper);                                  // only if he holds it (R1): a jumper's kept seat too
        if (t.getVehicle() instanceof ParaCarrierEntity c) {
            // a jump / stay / turned-back order's own "station" is a cabin cell: only its outside stations (if any) count
            Vec3 land = ship == null || o.jump || o.stay || o.back ? null : stationWorld(o, ship);
            if (land == null && ship != null) {
                for (int[] s : o.stations) {
                    land = world(ship, o.snap, s[0] + 0.5, s[1], s[2] + 0.5);
                    if (land != null) break;
                }
            }
            if (land != null && ParaRules.inWorld(land.x, land.z)) {
                t.stopRiding();
                Vec3 g = CrewSeats.stand(level, land.x, land.y, land.z);
                if (g != null) land = g;
                t.teleportTo(land.x, land.y, land.z);
                c.discard();
            } else if (o.lastWorld != null && ParaRules.inWorld(o.lastWorld.x, o.lastWorld.z)) {
                // K4: the plane is gone - his last world point on this order (container: ship deleted on the carrier's 1st tick)
                t.stopRiding();
                Vec3 g = CrewSeats.stand(level, o.lastWorld.x, o.lastWorld.y, o.lastWorld.z);
                Vec3 w = g != null && o.lastWorld.y - g.y <= ParaJumpRules.GROUNDED_SILL ? g : o.lastWorld;
                t.teleportTo(w.x, w.y, w.z);
                c.discard();
                log("%s set down at his last world point (%.1f, %.1f, %.1f)", t.getStringUUID(), w.x, w.y, w.z);
                // PA-2 B1: the plane vanished in the air - open his canopy now rather than let him fall
                if (g == null || o.lastWorld.y - g.y > ParaJumpRules.GROUNDED_SILL) ParaJumps.pullNow(t);
            } else if (!ParaCarrierTicker.release(c, why == null ? "order ended" : why)) {
                log("%s stays on carrier %s: no world point known yet, the orphan check retries", t.getStringUUID(), c.getStringUUID());
            }
        }
        if (!t.isPassenger() && !ParaRules.inWorld(t.getX(), t.getZ())) {
            // not riding and in shipyard coordinates (should not happen: every path above lands him or keeps him riding)
            if (o.lastWorld != null) {
                Vec3 g = CrewSeats.stand(level, o.lastWorld.x, o.lastWorld.y, o.lastWorld.z);
                Vec3 w = g != null ? g : o.lastWorld;
                t.teleportTo(w.x, w.y, w.z);
                log("%s set down at his last world point (%.1f, %.1f, %.1f)", t.getStringUUID(), w.x, w.y, w.z);
            } else {
                log("%s is on foot at a shipyard point and no world point is known (K4 not met)", t.getStringUUID());
            }
        }
        t.setParaState(ParatrooperEntity.FOLLOW);
        log("%s order ended%s: %s", t.getStringUUID(), why == null ? "" : " (" + why + ")", o);
    }

    /**
     * Code review 8.7 R3 / card 3.2-6: a carrier nobody drives (read back from a save, its order dropped by a chunk unload).
     * Its ship still there: the paratrooper sits back in the nearest free troop seat of that ship, else is set down at the
     * nearest entry's outside station (world point, on the ground); otherwise / for any other rider: the carrier's world
     * point. Carriers whose riders could not be set down anywhere are kept (tried again next tick).
     */
    static void orphan(ServerLevel level, ParaCarrierEntity c, long now) {
        Object ship = VsPhysics.shipAt(level, c.blockPosition());
        boolean all = true;
        for (Entity r : new ArrayList<>(c.getPassengers())) {
            if (ship != null && r instanceof ParatrooperEntity t && !has(t.getUUID())) {
                if (seatBack(level, ship, t, c, now)) continue;
                // PA-1 re-review L5 / PA-2 B1: in flight never to the outside station - a stay order keeps him in the cabin
                if (ParaJumps.inFlight(level, ship)) {
                    // the carrier is kept either way: his stay order drives it now, or the orphan check retries next tick
                    // (review 8.3 M3 container lostorders: discarding it here dropped him on foot in the cabin)
                    stayOrder(level, t, c, ship, now);
                    all = false;
                    continue;
                }
                if (toStation(level, ship, t, c)) continue;
            }
            if (!ParaCarrierTicker.setDown(c, r, "orphan (no boarding order drives it)")) all = false;
        }
        if (all) c.discard();
    }

    /** In flight an orphan with no free seat: a stay order drives his carrier where it is until the plane is down (B1). */
    static boolean stayOrder(ServerLevel level, ParatrooperEntity t, ParaCarrierEntity c, Object ship, long now) {
        HullSnapshot snap = HullSnapshot.take(level, ship);
        if (snap == null) return false;
        BlockPos here = c.blockPosition();
        int[] l = local(snap, here);
        ParaOrder o = new ParaOrder(t.getUUID(), t.owner() == null ? t.getUUID() : t.owner(), level.dimension(), VsPhysics.shipId(ship), snap, true,
                here, l, new ArrayList<>(), now);
        List<ShipRouteStep> r = new ArrayList<>();
        r.add(new ShipRouteStep(l[0], l[1], l[2], ShipRoute.WALK, false));
        r.add(new ShipRouteStep(l[0], l[1], l[2], ShipRoute.WALK, false));
        o.route = r;
        o.phase = ParaOrder.CARRIER;
        o.carrier = c.getUUID();
        o.onCarrierAt = now;
        o.stay = true;
        ORDERS.put(t.getUUID(), o);
        log("orphan carrier %s in flight: %s stays on it in the cabin (stay order)", c.getStringUUID(), t.getStringUUID());
        return true;
    }

    /**
     * PA-2: {@code t} (seated on {@code seat}) gets up and walks to the jump door's inside cell on a carrier; his seat stays
     * reserved (M2). Route = the boarding route from the door's outside cell, walked backwards, less its last (outside) cell.
     */
    @Nullable
    static ParaOrder jumpOrder(ServerLevel level, ParatrooperEntity t, BlockPos seat, Object ship, HullSnapshot snap, int[] doorStation, UUID owner, long now) {
        List<int[]> st = new ArrayList<>();
        st.add(doorStation);
        ParaOrder o = new ParaOrder(t.getUUID(), owner, level.dimension(), VsPhysics.shipId(ship), snap, true, seat, local(snap, seat), st, now);
        o.jump = true;
        ORDERS.put(t.getUUID(), o);
        plan(level, t, o, ship);
        return ORDERS.get(t.getUUID()) == o && o.phase == ParaOrder.CARRIER ? o : null;
    }

    static boolean seatBack(ServerLevel level, Object ship, ParatrooperEntity t, ParaCarrierEntity c, long now) {
        BlockPos best = null;
        double bd = Double.POSITIVE_INFINITY;
        for (BlockPos s : troopSeats(level, ship)) {
            if (!seatFree(level, s, now, t.getUUID())) continue;
            double d = s.distSqr(c.blockPosition());
            if (d < bd) {
                bd = d;
                best = s;
            }
        }
        if (best == null) return false;
        t.stopRiding();
        if (CrewSeats.sit(level, best, t)) {
            log("orphan carrier %s: %s sat back in troop seat %s", c.getStringUUID(), t.getStringUUID(), best.toShortString());
            return true;
        }
        t.startRiding(c, true);                                              // seat refused: on to the station
        return false;
    }

    static boolean toStation(ServerLevel level, Object ship, ParatrooperEntity t, ParaCarrierEntity c) {
        HullSnapshot snap = HullSnapshot.take(level, ship);
        if (snap == null) return false;
        Vec3 best = null;
        double bd = Double.POSITIVE_INFINITY;
        for (int[] s : stations(level, ship, snap)) {
            Vec3 y = snap.yardFeet(s[0], s[1], s[2]);
            double d = y.distanceToSqr(c.position());
            if (d >= bd) continue;
            Vec3 w = world(ship, snap, s[0] + 0.5, s[1], s[2] + 0.5);
            if (w == null || !ParaRules.inWorld(w.x, w.z)) continue;
            bd = d;
            best = w;
        }
        if (best == null) return false;
        Vec3 g = CrewSeats.stand(level, best.x, best.y, best.z);
        if (g != null) best = g;
        t.stopRiding();
        t.teleportTo(best.x, best.y, best.z);
        log("orphan carrier %s: %s set down at the nearest entry's station (%.1f, %.1f, %.1f)", c.getStringUUID(), t.getStringUUID(), best.x, best.y, best.z);
        return true;
    }

    // ------------------------------------------------------------------ lifecycle

    /** VS deleting / TAOV pooling a ship (any thread): its orders end at the next tick END (N3). */
    public static void shipGone(long shipId) {
        GONE.add(shipId);
    }

    /** {@code /radar_para clear}: the player's orders end quietly (their troopers are removed by the command). */
    public static void forget(ServerLevel level, UUID trooper) {
        ParaOrder o = ORDERS.remove(trooper);
        if (o != null) release(level, o.seat, o.trooper);
    }

    /** PA-2: {@code o}'s trooper is out of the door (hooked up): the order is done, his kept seat freed. */
    static void out(ServerLevel level, ParaOrder o) {
        ORDERS.remove(o.trooper);
        release(level, o.seat, o.trooper);
    }

    public static void clear() {
        ORDERS.clear();
        GONE.clear();
    }
}
