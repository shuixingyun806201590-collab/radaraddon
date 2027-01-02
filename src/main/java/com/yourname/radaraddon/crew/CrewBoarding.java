package com.yourname.radaraddon.crew;

import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * CREW-P1 card 3.2-3/4/5/6: the "all aboard" / "all off" commands and the world reads the boarding goal needs. Rules are in
 * {@link CrewSeatAssign} / {@link CrewBoardState} / {@link CrewApproach}; positions go through {@link CrewSeats#worldPos}
 * (TK-004). Loaded chunks only. Server thread only. Top-level.
 */
public final class CrewBoarding {
    private CrewBoarding() {}

    /** Ground "vehicle": seats not on a ship within this box around the clicked seat (card r2 review 12c). */
    static final int GROUND_BOX = 16;
    /** Our crew this close (world metres) to the clicked seat answer an "all aboard". */
    static final double CALL_RADIUS = 64;

    // ------------------------------------------------------------------ vehicle reads

    /** All crew seats of the vehicle the seat at {@code pos} belongs to (ship: its shipyard box; ground: 16-block box). */
    public static List<BlockPos> vehicleSeats(ServerLevel level, BlockPos pos) {
        List<BlockPos> out = new ArrayList<>();
        Object ship = VsPhysics.shipAt(level, pos);
        if (ship != null) {
            // user 11-19: the ship box and a live turret's cells (a turret's gunner seat stands outside VS's box once it is up)
            CrewShipScan.forEach(level, ship, be -> {
                if (CrewSeats.isSeatBe(be) && crewSeat(level, be.getBlockPos())) out.add(be.getBlockPos().immutable());
            });
        } else {
            ExistingBlockEntities.forEachBox(level, pos.getX() - GROUND_BOX, pos.getY() - GROUND_BOX, pos.getZ() - GROUND_BOX,
                    pos.getX() + GROUND_BOX, pos.getY() + GROUND_BOX, pos.getZ() + GROUND_BOX, be -> {
                        if (CrewSeats.isSeatBe(be) && crewSeat(level, be.getBlockPos()) && VsPhysics.shipAt(level, be.getBlockPos()) == null) out.add(be.getBlockPos().immutable());
                    });
        }
        return out;
    }

    /** CREW-P1b R15 / K3: only crew seats and the tank command seat (never a troop seat or anything else sharing the block entity). */
    static boolean crewSeat(ServerLevel level, BlockPos p) {
        return CrewRules.crewSeatBlock(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(level.getBlockState(p).getBlock()).toString());
    }

    /** The vehicle's world box: the ship's, or the seat block's own for a ground seat. */
    @Nullable
    static AABB vehicleBox(ServerLevel level, BlockPos seat) {
        Object ship = VsPhysics.shipAt(level, seat);
        if (ship != null) return VsPhysics.worldBounds(ship);
        Vec3 c = CrewSeats.blockWorld(level, seat);
        return c == null ? null : new AABB(c.x - 0.5, c.y - 0.5, c.z - 0.5, c.x + 0.5, c.y + 0.5, c.z + 0.5);
    }

    static double vehicleSpeed(ServerLevel level, BlockPos seat) {
        Object ship = VsPhysics.shipAt(level, seat);
        return ship == null ? 0 : VsPhysics.linearVelocity(ship).length();
    }

    static int role(ServerLevel level, BlockPos seat) {
        net.minecraft.world.level.block.Block blk = level.getBlockState(seat).getBlock();
        if (blk instanceof CrewSeatBlock b) return b.role();
        if (blk instanceof com.yourname.radaraddon.tank.TankCommandSeatBlock) return CrewSeatAssign.ROLE_COMMANDER;
        return CrewSeatAssign.ROLE_OTHER;
    }

    // ------------------------------------------------------------------ commands

    /**
     * "All aboard": {@code crew} (ours following the player, or TAOV crew from the NPC tool) are spread over the free seats of the
     * vehicle the clicked seat belongs to. Returns how many got a seat.
     */
    public static int board(ServerLevel level, BlockPos clicked, List<? extends PathfinderMob> crew, @Nullable ServerPlayer issuer) {
        CrewVehicle car = CrewFleet.at(level, clicked);
        if (car != null && (issuer == null || !car.member(issuer.getUUID()))) return 0;
        List<BlockPos> seats = vehicleSeats(level, clicked);
        long now = level.getGameTime();
        List<CrewAssignSeat> s = new ArrayList<>();
        for (BlockPos p : seats) {
            CrewSeatEntity se = CrewSeats.seatEntityAt(level, p);
            Vec3 w = CrewSeats.blockWorld(level, p);
            boolean taken = (se != null && !se.getPassengers().isEmpty())
                    || com.yourname.radaraddon.tank.TankSeatSessions.playerOccupied(level, p);
            s.add(new CrewAssignSeat(role(level, p), p.getX(), p.getY(), p.getZ(), CrewSeats.arr(w),
                    taken, CrewSeats.reservedByOf(level, p), CrewSeats.reservedUntilOf(level, p)));
        }
        List<CrewAssignCrew> c = new ArrayList<>();
        for (PathfinderMob m : crew) {
            if (car != null && (!(m instanceof CrewMember member) || member.owner()==null
                    || !member.owner().equals(car.recruits.get(m.getUUID()))
                    || !(car.manages(issuer.getUUID()) || issuer.getUUID().equals(member.owner())))) continue;
            Vec3 w = CrewSeats.worldPos(m);
            if (w != null && m.isAlive() && !(m.getVehicle() instanceof CrewSeatEntity)) c.add(new CrewAssignCrew(m.getUUID(), CrewSeats.arr(w)));
        }
        int n = 0;
        List<CrewOrder> sent = new ArrayList<>();
        List<UUID> who = new ArrayList<>();
        for (CrewAssignPick pick : CrewSeatAssign.assign(s, c, now)) {
            BlockPos seat = seats.get(pick.seat());
            if (!CrewSeats.reserveSeat(level, seat, pick.crew(), now + CrewRules.RESERVATION_TICKS)) continue;
            if (car!=null && car.stoodDown.remove(pick.crew())) CrewVehicleData.get(level.getServer()).setDirty();
            CrewOrder o = new CrewOrder(level.dimension(), seat, issuer == null ? null : issuer.getUUID(), now);
            CrewOrders.put(pick.crew(), o);
            if (level.getEntity(pick.crew()) instanceof CrewMember cm) cm.setHold(null, CrewCommandRules.ORDER_FOLLOW);   // CREW-UI1
            sent.add(o);
            who.add(pick.crew());
            n++;
        }
        // CREW-P1b 3.6 "К машине!": several crew to a ship -> line up in front of it first (commander on the right flank)
        if (sent.size() > 1) lineUp(level, clicked, sent, who, true, issuer == null ? null : issuer.getUUID());
        CrewSeats.log("board: %d seat(s) on the vehicle, %d crew called, %d sent", seats.size(), c.size(), n);
        return n;
    }

    /**
     * Line places by role (commander, gunner, driver, others); boarding: start the drill (FORM_IN), each man after his own
     * reaction time, and the mounting order (CREW-P1c: driver first, commander last, {@link CrewRules#MOUNT_GAP} apart).
     */
    static void lineUp(ServerLevel level, BlockPos clicked, List<CrewOrder> orders, List<UUID> who, boolean boarding, @Nullable UUID issuer) {
        Integer[] idx = new Integer[orders.size()];
        for (int i = 0; i < idx.length; i++) idx[i] = i;
        int[] ranks = new int[idx.length];
        for (int i = 0; i < idx.length; i++) ranks[i] = rank(role(level, orders.get(i).seat));
        java.util.Arrays.sort(idx, java.util.Comparator.comparingInt(i -> ranks[i]));
        List<UUID> sorted = new ArrayList<>();
        for (int k = 0; k < idx.length; k++) {
            CrewOrder o = orders.get(idx[k]);
            o.formK = k;
            o.formN = idx.length;
            sorted.add(who.get(idx[k]));
        }
        if (!boarding) {
            CrewDrills.startOut(level, clicked, sorted, issuer);
            return;
        }
        Integer[] mount = idx.clone();
        java.util.Arrays.sort(mount, java.util.Comparator.comparingInt(i -> CrewRules.mountPos(ranks[i])));
        long now = level.getGameTime();
        for (int n = 0; n < mount.length; n++) {
            UUID u = who.get(mount[n]);
            long bits = u.getMostSignificantBits() ^ u.getLeastSignificantBits();
            CrewOrder o = orders.get(mount[n]);
            o.mountDelay = CrewRules.mountDelay(n) + CrewRules.personalDelay(bits);
            o.holdUntil = now + CrewRules.personalDelay(bits);           // "К машине!": everybody reacts a little differently
        }
        if (CrewDrills.startIn(level, clicked, sorted, issuer)) for (CrewOrder o : orders) o.state = CrewBoardState.FORM_IN;
    }

    /** Line order: commander on the right flank, then gunner, driver, anybody else. */
    static int rank(int role) {
        return role == CrewSeatAssign.ROLE_COMMANDER ? 0 : role == CrewSeatAssign.ROLE_GUNNER ? 1 : role == CrewSeatAssign.ROLE_DRIVER ? 2 : 3;
    }

    /** "All off" for the player's own crew on the vehicle of the clicked seat. Returns how many got off. */
    public static int allOff(ServerLevel level, BlockPos clicked, ServerPlayer owner) {
        int n = 0;
        List<CrewOrder> leaving = new ArrayList<>();
        List<UUID> leavingWho = new ArrayList<>();
        for (BlockPos p : vehicleSeats(level, clicked)) {
            CrewSeatEntity se = CrewSeats.seatEntityAt(level, p);
            if (se == null) continue;
            for (Entity e : new ArrayList<>(se.getPassengers())) {
                if (e instanceof CrewMember m && owner.getUUID().equals(m.owner())) {
                    int before = n;
                    if (leaveByRoute(level, se, m, p, owner)) {
                        n++;
                        leaving.add(CrewOrders.get(m.getUUID()));
                        leavingWho.add(m.getUUID());
                    }
                    else if (CrewSeats.standOne(level, se, m)) n++;
                    else owner.displayClientMessage(Component.translatable("crew.radaraddon.no_spot", m.getDisplayName()), false);
                    CrewVehicle car=CrewFleet.at(level,p);
                    if (n>before && car!=null && car.recruits.containsKey(m.getUUID()) && car.stoodDown.add(m.getUUID()))
                        CrewVehicleData.get(level.getServer()).setDirty();
                }
            }
        }
        if (!leaving.isEmpty()) lineUp(level, clicked, leaving, leavingWho, false, owner.getUUID());
        return n;
    }

    /**
     * CREW-P1b (R2): get off along the hull route - stand up in the seat's cell (the seat entity would land it beside the vehicle),
     * then a leaving order walks it out (open the hatch, climb out, close it, down). False: no route / moving -> the P1 way.
     */
    static boolean leaveByRoute(ServerLevel level, CrewSeatEntity se, CrewMember m, BlockPos seat, ServerPlayer owner) {
        if (!(vehicleSpeed(level, seat) <= CrewRules.BOARD_MAX_SPEED)) return false;
        CrewRoutes.Plan p = CrewRoutes.plan(level, m, seat, true, null);
        long now = level.getGameTime();
        if (p.run() == null && p.retry()) {
            // code review C4: out of route searches this tick (more than ROUTES_PER_TICK leaving at once) -> plan next tick, still
            // seated; the order exists now so the line-up counts him
            CrewOrder o = new CrewOrder(level.dimension(), seat, owner.getUUID(), now);
            o.exit = true;
            o.state = CrewBoardState.EXIT;
            CrewOrders.put(m.getUUID(), o);
            CrewRoutes.deferExit(m.getUUID(), level.dimension(), seat);
            CrewSeats.log("%s leaving seat %s: route search next tick", m.getStringUUID(), seat.toShortString());
            return true;
        }
        if (p.run() == null) {
            CrewSeats.log("%s leaving seat %s: no hull route (%s), the P1 way", m.getStringUUID(), seat.toShortString(), p.why());
            return false;
        }
        if (!standUp(level, m, seat, p.run())) return false;
        CrewOrder o = new CrewOrder(level.dimension(), seat, owner.getUUID(), now);
        o.exit = true;
        o.state = CrewBoardState.EXIT;
        CrewOrders.put(m.getUUID(), o);
        return true;
    }

    /** Stand up in the seat's cell, carried, on the planned leaving run (started). False: no seat point (run aborted). */
    static boolean standUp(ServerLevel level, PathfinderMob m, BlockPos seat, CrewRouteRun run) {
        Vec3 at = CrewSeats.blockWorld(level, seat);
        if (at == null) {
            CrewRoutes.abort(level, m, "no seat point");
            return false;
        }
        CrewSeats.releasing = true;
        try {
            m.stopRiding();
            // stay in the seat's cell, carried (no collision): the first move out of the seat is scripted (no room to stand up
            // under a 1-high roof)
            m.noPhysics = true;
            run.physicsOff = true;
            m.teleportTo(at.x, at.y - 0.5, at.z);
        } finally {
            CrewSeats.releasing = false;
        }
        com.yourname.radaraddon.hullwalk.mc.HullDrag.markOnShip(m, run.shipId);
        run.started = true;
        run.lastProgress = level.getGameTime();
        CrewSeats.log("%s stands up from seat %s to leave by the hull route", m.getStringUUID(), seat.toShortString());
        return true;
    }

    /** True if the player has one of their own crew seated on the vehicle of the clicked seat. */
    public static boolean hasOwnSeated(ServerLevel level, BlockPos clicked, ServerPlayer owner) {
        for (BlockPos p : vehicleSeats(level, clicked)) {
            CrewSeatEntity se = CrewSeats.seatEntityAt(level, p);
            if (se != null) for (Entity e : se.getPassengers()) if (e instanceof CrewMember m && owner.getUUID().equals(m.owner())) return true;
        }
        return false;
    }

    /** The player's own crew in this level, alive, not seated, within {@link #CALL_RADIUS} world metres of {@code near}. */
    public static List<CrewMember> callable(ServerLevel level, ServerPlayer owner, Vec3 near) {
        List<CrewMember> out = new ArrayList<>();
        for (UUID id : CrewRoster.get(level.getServer()).crewOf(owner.getUUID())) {
            Entity e = level.getEntity(id);
            // code review 7: only a crew seat counts as "seated"; one carried off by a boat / cart / Create seat can be called
            // (CrewSeats.sit takes it off whatever it rides first)
            if (!(e instanceof CrewMember m) || !m.isAlive() || m.getVehicle() instanceof CrewSeatEntity) continue;
            Vec3 w = CrewSeats.worldPos(m);
            if (w != null && near != null && w.distanceTo(near) <= CALL_RADIUS) out.add(m);
        }
        return out;
    }

    // ------------------------------------------------------------------ order bookkeeping

    static boolean reservationMine(ServerLevel level, CrewOrder o, UUID crew) {
        return crew.equals(CrewSeats.reservedByOf(level, o.seat)) && CrewSeats.reservedUntilOf(level, o.seat) > level.getGameTime();
    }

    /** Ends an order: frees the reservation if it is still this crew member's, tells the issuer why when there is a reason key. */
    static void end(ServerLevel level, LivingEntity crew, @Nullable String reasonKey) {
        if (crew instanceof PathfinderMob pm) CrewRoutes.abort(level, pm, "order ended");   // CREW-P1b R8: the one way out
        CrewOrder o = CrewOrders.get(crew.getUUID());
        CrewOrders.remove(crew.getUUID());
        if (o == null) return;
        if (crew.getUUID().equals(CrewSeats.reservedByOf(level, o.seat))) CrewSeats.reserveSeat(level, o.seat, null, 0);
        ServerPlayer p = reasonKey == null || o.issuer == null ? null : level.getServer().getPlayerList().getPlayer(o.issuer);
        if (p != null) p.displayClientMessage(Component.translatable(reasonKey, crew.getDisplayName()), false);
    }

    /** A standable world point beside the vehicle for the order's seat (nearest edge, then the four fallbacks); null if none. */
    @Nullable
    static Vec3 approach(ServerLevel level, CrewOrder o) {
        AABB box = vehicleBox(level, o.seat);
        Vec3 sw = CrewSeats.blockWorld(level, o.seat);
        if (box == null || sw == null) return null;
        double[] mn = {box.minX, box.minY, box.minZ}, mx = {box.maxX, box.maxY, box.maxZ};
        double[] ap = CrewApproach.approach(mn, mx, CrewSeats.arr(sw));
        Vec3 v = ap == null ? null : CrewSeats.stand(level, ap[0], box.minY, ap[1]);
        if (v != null) return v;
        double[][] cs = CrewApproach.candidates(mn, mx);
        if (cs != null) for (double[] c : cs) {
            v = CrewSeats.stand(level, c[0], box.minY, c[1]);
            if (v != null) return v;
        }
        return null;
    }

    /** CREW-P1b (R8): put {@code mob} on standable world ground beside the vehicle of {@code seat} (the P1 landing). */
    static void landBeside(ServerLevel level, LivingEntity mob, BlockPos seat) {
        AABB box = vehicleBox(level, seat);
        Vec3 sw = CrewSeats.blockWorld(level, seat);
        Vec3 at = null;
        if (box != null && sw != null) {
            double[] mn = {box.minX, box.minY, box.minZ}, mx = {box.maxX, box.maxY, box.maxZ};
            double[] ap = CrewApproach.approach(mn, mx, CrewSeats.arr(sw));
            if (ap != null) at = CrewSeats.stand(level, ap[0], box.minY, ap[1]);
            double[][] cs = CrewApproach.candidates(mn, mx);
            if (at == null && cs != null) for (double[] c : cs) if ((at = CrewSeats.stand(level, c[0], box.minY, c[1])) != null) break;
        }
        if (at != null) {
            mob.teleportTo(at.x, at.y, at.z);
            CrewSeats.log("%s set down beside the vehicle at (%.1f, %.1f, %.1f)", mob.getStringUUID(), at.x, at.y, at.z);
            CrewSeats.watchLanding(mob, "set down beside the vehicle");
        }
    }

    /** Does a block entity exist for the seat (loaded)? */
    static boolean seatLoaded(ServerLevel level, BlockPos seat) {
        return CrewSeats.isSeatBe(ExistingBlockEntities.get(level, seat));
    }
}
