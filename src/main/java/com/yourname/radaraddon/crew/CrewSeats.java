package com.yourname.radaraddon.crew;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import com.yourname.radaraddon.world.LoadedBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * CREW-P1: server-side seat glue (card 3.1 / 3.2 / 3.3). All rules live in the pure classes ({@link CrewSeatCheck},
 * {@link CrewApproach}, {@link CrewRules}); this class only reads the world (loaded chunks only), converts shipyard points to
 * world points (TK-004 / TK-018 #10) and carries out the result. Server thread only. Top-level.
 */
public final class CrewSeats {
    private CrewSeats() {}

    /** Seat entity sits this far above the seat block's bottom (rider's feet land on the 0.5 seat top). */
    static final double SEAT_ENTITY_Y = 0.35;

    /**
     * True while this class itself takes riders off a seat (stand / eject / kill). Step 3's dismount guard (EntityMountEvent) lets
     * a crew member off only while this is set (r4 review 10). Server thread only.
     */
    static boolean releasing;
    private static boolean warnedHookMissed;
    private static boolean warnedOffThread;

    // ------------------------------------------------------------------ coordinates

    /** An entity's world position: shipyard positions go through the ship (simulation transform); null if not a world point. */
    @Nullable
    public static Vec3 worldPos(@Nullable Entity e) {
        if (e == null) return null;
        Vec3 p = e.position();
        if (CrewRules.inWorld(p.x, p.z)) return p;
        Object ship = VsPhysics.shipAt(e.level(), e.blockPosition());
        Vec3 w = ship == null ? null : VsPhysics.pointToWorld(ship, p, false);
        return w != null && CrewRules.inWorld(w.x, w.z) ? w : null;
    }

    /** A block's centre as a world point (through its ship when it is on one); null if not convertible. */
    @Nullable
    public static Vec3 blockWorld(ServerLevel level, BlockPos pos) {
        // user 11-18: a seat (any live block) on an active turret is where the turret carries its cell now (unchanged otherwise)
        Vec3 c = com.yourname.radaraddon.turret.TurretFrames.point(level, pos, Vec3.atCenterOf(pos), 1f);
        if (CrewRules.inWorld(c.x, c.z)) return c;
        Object ship = VsPhysics.shipAt(level, pos);
        Vec3 w = ship == null ? null : VsPhysics.pointToWorld(ship, c, false);
        return w != null && CrewRules.inWorld(w.x, w.z) ? w : null;
    }

    static double[] arr(Vec3 v) {
        return v == null ? null : new double[]{v.x, v.y, v.z};
    }

    // ------------------------------------------------------------------ per-tick ship lookup cache (code review 4)

    private static final java.util.Map<net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level>,
            it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<Object>> SHIP_CACHE = new java.util.HashMap<>();
    private static final Object NO_SHIP = new Object();
    private static long shipCacheTick = Long.MIN_VALUE;

    /**
     * {@link VsPhysics#shipAt} for a shipyard position, remembered per chunk for the current game tick: every seat of one ship
     * shares one lookup (a ship's shipyard chunks belong to it alone). World positions are not cached. Server thread only.
     */
    @Nullable
    static Object shipAtCached(ServerLevel level, BlockPos pos) {
        if (CrewRules.inWorld(pos.getX(), pos.getZ())) return VsPhysics.shipAt(level, pos);
        long t = level.getGameTime();
        if (t != shipCacheTick) {
            SHIP_CACHE.clear();
            shipCacheTick = t;
        }
        var byChunk = SHIP_CACHE.computeIfAbsent(level.dimension(), k -> new it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<>());
        long key = net.minecraft.world.level.ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4);
        Object s = byChunk.get(key);
        if (s == null) {
            s = VsPhysics.shipAt(level, pos);
            byChunk.put(key, s == null ? NO_SHIP : s);
        }
        return s == NO_SHIP ? null : s;
    }

    static void clearShipCache() {
        SHIP_CACHE.clear();
        shipCacheTick = Long.MIN_VALUE;
    }

    // ------------------------------------------------------------------ seat entity lookup / sitting

    /**
     * The seat entity bound to the seat at {@code pos}, from {@link CrewSeatTicker}'s registry - not a spatial lookup: a seat
     * entity that just followed its seat into a new ship's shipyard can sit for a second or two in an entity section the level
     * does not list (container re-runs 11-17: the level listed 0 seat entities for that seat id ~1-2 s after assembly, while the
     * rider was still on it); a miss there would let {@link #sit} make a second seat entity for the same seat.
     */
    @Nullable
    public static CrewSeatEntity seatEntityAt(ServerLevel level, BlockPos pos) {
        return CrewSeatTicker.at(level, pos);
    }

    @Nullable
    static CrewSeatBlockEntity seatBe(ServerLevel level, BlockPos pos) {
        BlockEntity be = ExistingBlockEntities.get(level, pos);
        return be instanceof CrewSeatBlockEntity c ? c : null;
    }

    static boolean isSeatBlock(net.minecraft.world.level.block.Block b) {
        return b instanceof CrewSeatBlock || b instanceof com.yourname.radaraddon.tank.TankCommandSeatBlock;
    }

    static boolean isSeatBe(@Nullable BlockEntity be) {
        return be instanceof CrewSeatBlockEntity || be instanceof com.yourname.radaraddon.tank.TankSeatBlockEntity;
    }

    @Nullable
    static UUID seatIdOf(@Nullable BlockEntity be) {
        if (be instanceof CrewSeatBlockEntity c) return c.seatId();
        if (be instanceof com.yourname.radaraddon.tank.TankSeatBlockEntity t) return t.seatId();
        return null;
    }

    @Nullable
    static UUID reservedByOf(ServerLevel level, BlockPos pos) {
        BlockEntity be = ExistingBlockEntities.get(level, pos);
        if (be instanceof CrewSeatBlockEntity c) return c.reservedBy();
        if (be instanceof com.yourname.radaraddon.tank.TankSeatBlockEntity t) return t.reservedBy();
        return null;
    }

    static long reservedUntilOf(ServerLevel level, BlockPos pos) {
        BlockEntity be = ExistingBlockEntities.get(level, pos);
        if (be instanceof CrewSeatBlockEntity c) return c.reservedUntil();
        if (be instanceof com.yourname.radaraddon.tank.TankSeatBlockEntity t) return t.reservedUntil();
        return 0;
    }

    static boolean reserveSeat(ServerLevel level, BlockPos pos, @Nullable UUID who, long until) {
        BlockEntity be = ExistingBlockEntities.get(level, pos);
        if (be instanceof CrewSeatBlockEntity c) { c.reserve(who, until); return true; }
        if (be instanceof com.yourname.radaraddon.tank.TankSeatBlockEntity t) { t.reserve(who, until); return true; }
        return false;
    }

    /** Puts {@code rider} on the seat at {@code pos}. False if no seat there or it is taken. */
    public static boolean sit(ServerLevel level, BlockPos pos, LivingEntity rider) {
        BlockEntity be = ExistingBlockEntities.get(level, pos);
        UUID sid = seatIdOf(be);
        if (sid == null || rider == null || !rider.isAlive()) return false;
        if (com.yourname.radaraddon.tank.TankSeatSessions.playerOccupied(level, pos)) return false;
        CrewSeatEntity seat = seatEntityAt(level, pos);
        if (seat != null && !seat.getPassengers().isEmpty()) return false;
        if (seat == null) {
            // code review 1: a seat entity of this seat id that lost its block still holds riders -> this is its seat on the move;
            // probe it now and never create a second seat entity beside it (the old one would see the seat "taken" and kill)
            CrewSeatEntity twin = CrewSeatTicker.riddenTwin(level, sid);
            if (twin != null && footing(level, twin) != CrewSeatCheck.PRESENT) {
                checkSeat(level, twin, true);
                log("seat %s at %s not offered: its riders' seat entity is still relocating (now at %s)", sid, pos.toShortString(),
                        twin.seatPos == null ? "?" : twin.seatPos.toShortString());
                return false;
            }
            seat = new CrewSeatEntity(CrewContent.SEAT_ENTITY, level);
            seat.setPos(pos.getX() + 0.5, pos.getY() + SEAT_ENTITY_Y, pos.getZ() + 0.5);
            seat.bind(sid, pos);
            remember(level, seat);
            if (!level.addFreshEntity(seat)) return false;
        }
        if (rider.isPassenger()) rider.stopRiding();
        boolean ok = rider.startRiding(seat, true);
        if (ok) log("sat %s on seat %s at %s", rider.getStringUUID(), sid, pos.toShortString());
        return ok;
    }

    /**
     * Right click with an empty hand (card 3.2-6): free seat -> the player sits. Own crew member on it -> it gets up (to a safe
     * world point) and is sent to another free seat of the vehicle (or follows), the player sits. Someone else's crew, a TAOV crew
     * NPC (no owner: use the NPC tool) or a player on it -> refused.
     */
    public static void playerUse(ServerLevel level, BlockPos pos, ServerPlayer player) {
        CrewSeatEntity seat = seatEntityAt(level, pos);
        Entity occupant = seat == null || seat.getPassengers().isEmpty() ? null : seat.getPassengers().get(0);
        if (CrewFleet.useSeat(level, pos, player, occupant)) return;
        if (occupant == null) {
            if (!sit(level, pos, player)) player.displayClientMessage(Component.translatable("crew.radaraddon.seat_taken"), true);
            return;
        }
        if (occupant instanceof CrewMember m && player.getUUID().equals(m.owner())) {
            if (!standOne(level, seat, m)) {
                player.displayClientMessage(Component.translatable("crew.radaraddon.no_spot", m.getDisplayName()), true);
                return;
            }
            sit(level, pos, player);
            CrewBoarding.board(level, pos, java.util.List.of(m), player);
            return;
        }
        player.displayClientMessage(Component.translatable(CrewKinds.isTaovCrew(occupant) ? "crew.radaraddon.seat_taken_taov"
                : "crew.radaraddon.seat_taken"), true);
    }

    /** One rider off, alive, at a safe world point beside the vehicle; false (stays seated) when there is none. */
    public static boolean standOne(ServerLevel level, CrewSeatEntity seat, Entity rider) {
        // user 11-18 ("下车会掉进地里"): only a point outside the hull (no "at the seat" fallback inside it - VS pushes a body that
        // overlaps the hull out, possibly down into the ground); none -> stays seated (returns false)
        Vec3 at = rider instanceof LivingEntity le ? dismountOutside(level, seat, le) : null;
        boolean onShip = seat.seatPos != null && VsPhysics.shipAt(level, seat.seatPos) != null;
        if (at == null && !onShip) {
            Vec3 sw = seat.seatPos == null ? null : blockWorld(level, seat.seatPos);
            if (sw != null) for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {2, 0}, {-2, 0}, {0, 2}, {0, -2}}) {
                at = stand(level, sw.x + d[0], sw.y, sw.z + d[1]);
                if (at != null) break;
            }
        }
        if (at == null) return false;
        releasing = true;
        try {
            rider.stopRiding();
            rider.teleportTo(at.x, at.y, at.z);
        } finally {
            releasing = false;
        }
        log("%s got off seat %s at (%.1f, %.1f, %.1f)", rider.getStringUUID(), seat.seatId, at.x, at.y, at.z);
        watchLanding(rider, "got off seat " + seat.seatId);
        return true;
    }

    // ------------------------------------------------------------------ the seat going away

    /** Fast path (player broke it / explosion): riders die (players only get off). */
    public static void seatDestroyed(ServerLevel level, BlockPos pos, String why) {
        CrewSeatEntity seat = seatEntityAt(level, pos);
        if (seat != null) killRiders(level, seat, why);
    }

    /**
     * The seat block left its cell without a moving flag (VS assembly, a weapon setting air, a command): nothing dies here. The
     * seat entity probes every tick for {@link CrewRules#SEAT_PROBE_TICKS} (code review 1) so a VS move is followed before the
     * hull drifts away; a real removal is still found by the interval check (two misses).
     */
    public static void seatLeftCell(ServerLevel level, BlockPos pos) {
        CrewSeatEntity seat = seatEntityAt(level, pos);
        if (seat == null || seat.getPassengers().isEmpty()) return;
        long now = level.getGameTime();
        seat.removedAt = now;
        seat.probeUntil = now + CrewRules.SEAT_PROBE_TICKS;
        log("seat %s left %s (not moving): probing", seat.seatId, pos.toShortString());
    }

    /** Create contraption carried the seat away (isMoving=true): riders get off alive, at a world point. */
    public static void seatCarriedAway(ServerLevel level, BlockPos pos) {
        CrewSeatEntity seat = seatEntityAt(level, pos);
        if (seat == null) return;
        log("seat at %s carried away by a contraption: riders get off", pos.toShortString());
        eject(seat, null);
    }

    /** Every rider off (alive) - at {@code at} when given (a world point), else at the seat's own dismount point; seat discarded. */
    static void eject(CrewSeatEntity seat, @Nullable Vec3 at) {
        releasing = true;
        try {
            for (Entity p : new ArrayList<>(seat.getPassengers())) {
                p.stopRiding();
                if (at != null) p.teleportTo(at.x, at.y, at.z);
            }
        } finally {
            releasing = false;
        }
        seat.discard();
    }

    static void killRiders(ServerLevel level, CrewSeatEntity seat, String why) {
        releasing = true;
        try {
            for (Entity p : new ArrayList<>(seat.getPassengers())) {
                if (p instanceof Player) {
                    p.stopRiding();
                } else if (p instanceof LivingEntity le) {
                    log("rider %s dies: seat %s gone (%s)", le.getStringUUID(), seat.seatId(), why);
                    le.hurt(level.damageSources().genericKill(), Float.MAX_VALUE);
                    if (le.isPassenger()) le.stopRiding();
                }
            }
        } finally {
            releasing = false;
        }
        seat.discard();
    }

    // ------------------------------------------------------------------ the ship going away (card 3.3b)

    /**
     * VS is about to delete {@code ship} (MixinVsServerDeleteShip -> VsPhysics.shipDeleting): while its transform still works,
     * move every seat entity on it, riders included, to its world point and start the ship-gone clock. The seat check then follows
     * a seat that reappears in the world (disassembly) or lets everyone off alive after the grace. Server thread only; off it,
     * nothing is touched (the polling fallback still acts).
     */
    public static void shipDeleting(Object ship) {
        long id = VsPhysics.shipId(ship);
        if (onServerThread()) CrewDrive.shipGone(id);               // CREW-P2: no drive session kept for a deleted ship
        if (onServerThread()) CrewGun.shipGone(id);                 // CREW-P3: nor a gun session / ammo count
        // code review 9: thread first, before touching the (not thread-safe) seat registry
        if (!onServerThread()) {
            if (!warnedOffThread) {
                warnedOffThread = true;
                com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("[CREW] ship {} deleted off the server thread: crew seats left to the polling fallback", id);
            }
            return;
        }
        for (CrewSeatEntity seat : CrewSeatTicker.snapshot()) {
            if (seat.isRemoved() || seat.seatPos == null || !(seat.level() instanceof ServerLevel level)) continue;
            if (CrewRules.inWorld(seat.seatPos.getX(), seat.seatPos.getZ())) continue;
            Object on = VsPhysics.shipAt(level, seat.seatPos);
            if (on == null || VsPhysics.shipId(on) != id) continue;
            remember(level, seat);
            Vec3 w = VsPhysics.pointToWorld(ship, seat.position(), false);
            seat.goneAt = level.getGameTime();
            if (w != null && CrewRules.inWorld(w.x, w.z)) {
                seat.teleportTo(w.x, w.y, w.z);
                log("ship %d deleted: seat %s and %d rider(s) moved out of the shipyard to (%.1f, %.1f, %.1f)", id, seat.seatId,
                        seat.getPassengers().size(), w.x, w.y, w.z);
            } else {
                com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("[CREW] ship {} deleted: seat {} has no world point ({}), left for the seat check",
                        id, seat.seatId, w);
            }
        }
    }

    /** TAOV put the hull back into its AI pool (r4 review 5): everyone off at the last known world point, before the next AI. */
    public static void shipPooled(long id) {
        if (!onServerThread()) {   // code review 9: keep the id, act at the next server tick
            POOLED_LATER.add(id);
            return;
        }
        CrewDrive.shipGone(id);                                       // CREW-P2 (TK-018 #1): no session inherited by the next AI
        CrewGun.shipGone(id);                                         // CREW-P3: the same for the gun
        for (CrewSeatEntity seat : CrewSeatTicker.snapshot()) {
            if (seat.isRemoved() || seat.seatPos == null || !(seat.level() instanceof ServerLevel level)) continue;
            Object on = VsPhysics.shipAt(level, seat.seatPos);
            if (on == null || VsPhysics.shipId(on) != id) continue;
            Vec3 at = lastKnown(level, seat);
            log("ship %d went back to TAOV's pool: seat %s riders get off at %s", id, seat.seatId, at);
            if (at != null) eject(seat, at);
            else com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("[CREW] pooled ship {}: seat {} has no known world point, riders kept", id, seat.seatId);
        }
    }

    private static final java.util.concurrent.ConcurrentLinkedQueue<Long> POOLED_LATER = new java.util.concurrent.ConcurrentLinkedQueue<>();

    static boolean onServerThread() {
        net.minecraft.server.MinecraftServer s = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
        return s != null && s.isSameThread();
    }

    static void clearLater() {
        POOLED_LATER.clear();
    }

    /** Pool notices that arrived off the server thread (code review 9). Server tick END. */
    static void drainLater() {
        Long id;
        while ((id = POOLED_LATER.poll()) != null) shipPooled(id);
    }

    // ------------------------------------------------------------------ seat entity tick (card 3.3)

    /**
     * Called by {@link CrewSeatTicker} at the server tick START (fast "ship gone" check only) and END (everything), whether or not
     * the seat entity's chunk ticks. START + END both look so a deletion made by anyone mid-tick is seen before the next chunk unload.
     */
    static void tickSeatEntity(ServerLevel level, CrewSeatEntity seat, boolean end) {
        if (seat.isRemoved() || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return;
        // code review 4: the START look only exists for when the deleteShip hook is missing; with it, END does everything
        if (!end && VsPhysics.deleteHookInstalled()) return;
        if (seat.seatId == null || seat.seatPos == null) {
            eject(seat, null);   // code review 8: with the release flag; riders land at the dismount point, never in the shipyard
            return;
        }
        if (seat.getPassengers().isEmpty()) {
            if (end && ++seat.emptyTicks >= CrewRules.EMPTY_SEAT_DISCARD_TICKS) seat.discard();
            return;
        }
        if (end) seat.emptyTicks = 0;
        if (seat.probeUntil >= level.getGameTime()) {
            checkSeat(level, seat, true);
            return;
        }
        // a shipyard seat whose ship just went away is handled at once: the shipyard chunk unloads within a tick or two and takes
        // the seat entity and its riders out of the world with it (container real-VS spike 11-17); one claim lookup per tick
        boolean yard = !CrewRules.inWorld(seat.seatPos.getX(), seat.seatPos.getZ());
        if ((yard && shipAtCached(level, seat.seatPos) == null)
                || (end && (level.getGameTime() + (seat.getId() & 15)) % CrewRules.SEAT_CHECK_INTERVAL == 0)) {
            checkSeat(level, seat);
        }
    }

    static int footing(ServerLevel level, CrewSeatEntity seat) {
        // a shipyard position whose ship is gone is an orphan before anything else: its chunk may never load again
        if (!CrewRules.inWorld(seat.seatPos.getX(), seat.seatPos.getZ()) && shipAtCached(level, seat.seatPos) == null) {
            return CrewSeatCheck.ORPHAN;
        }
        BlockState st = LoadedBlocks.state(level, seat.seatPos);
        if (st == null) return CrewSeatCheck.UNLOADED;
        if (!isSeatBlock(st.getBlock())) return CrewSeatCheck.ABSENT;
        BlockEntity be = ExistingBlockEntities.get(level, seat.seatPos);
        if (be == null) return CrewSeatCheck.UNLOADED;
        UUID sid = seatIdOf(be);
        return sid != null && sid.equals(seat.seatId) ? CrewSeatCheck.PRESENT : CrewSeatCheck.ABSENT;
    }

    static void checkSeat(ServerLevel level, CrewSeatEntity seat) {
        checkSeat(level, seat, false);
    }

    /** {@code probe}: one of the per-tick looks after the block left its cell - acts only on finding the seat (code review 1). */
    static void checkSeat(ServerLevel level, CrewSeatEntity seat, boolean probe) {
        int foot = footing(level, seat);
        long now = level.getGameTime();
        if (foot == CrewSeatCheck.PRESENT) {
            remember(level, seat);
            seat.misses = 0;
            seat.goneAt = -1;
            seat.removedAt = -1;
            seat.probeUntil = -1;
            return;
        }
        if (foot == CrewSeatCheck.UNLOADED && seat.goneAt < 0) return;
        if (foot == CrewSeatCheck.ORPHAN && seat.goneAt < 0 && !warnedHookMissed) {
            warnedHookMissed = true;
            com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("[CREW] seat {} found its ship gone without the deleteShip hook firing: "
                    + "polling fallback in use (riders may already have left the world with the shipyard chunk)", seat.seatId);
        }
        // reference: where the seat entity is right now if that is a world point (ground, or ship still there), else last known
        Vec3 nowWorld = worldPos(seat);
        double[] ref;
        double threshold;
        if (nowWorld != null) {
            ref = arr(nowWorld);
            threshold = CrewRules.relocateThreshold(0, 0);
        } else {
            ref = seat.lastWorld;
            threshold = CrewRules.relocateThreshold(seat.lastSpeed, now - seat.lastTick);
        }
        List<BlockPos> where = new ArrayList<>();
        List<CrewSeatCandidate> cands = new ArrayList<>();
        double fastest = 0;
        for (CrewSeatWhere w : CrewSeatIndex.find(seat.seatId)) {
            if (!w.dim().equals(level.dimension()) || w.pos().equals(seat.seatPos)) continue;
            Vec3 cw = blockWorld(level, w.pos());
            CrewSeatEntity other = seatEntityAt(level, w.pos());
            where.add(w.pos());
            cands.add(new CrewSeatCandidate(arr(cw), other != null && other != seat));
            Object on = VsPhysics.shipAt(level, w.pos());
            if (on != null) fastest = Math.max(fastest, VsPhysics.linearVelocity(on).length());
        }
        // code review 1: the block left its cell at removedAt; a hull assembled in mid-air has been falling (or flying) since,
        // so the reach grows with the candidate ship's speed x the time since, like the moving-ship case
        // only inside the probe window (code re-review 3): afterwards a seat truly shot away must not be "found" on a twin car
        if (nowWorld != null && seat.removedAt >= 0 && now <= seat.probeUntil) threshold = CrewRules.relocateThreshold(fastest, now - seat.removedAt);
        CrewSeatVerdict r = probe ? CrewSeatCheck.probe(foot, cands, ref, threshold, seat.misses, now, seat.goneAt)
                : CrewSeatCheck.check(foot, cands, ref, threshold, seat.misses, now, seat.goneAt);
        if ((seat.goneAt >= 0 || r.goneAt() >= 0) && r.action() != CrewSeatCheck.WAIT) {
            log("seat %s ship-gone check: footing %d, %d candidate(s), action %d", seat.seatId, foot, cands.size(), r.action());
        }
        seat.misses = r.misses();
        seat.goneAt = r.goneAt();
        switch (r.action()) {
            case CrewSeatCheck.MOVE -> moveTo(level, seat, where.get(r.target()));
            case CrewSeatCheck.MISS -> log("seat %s missing at %s (miss %d)", seat.seatId, seat.seatPos.toShortString(), r.misses());
            case CrewSeatCheck.DIE -> killRiders(level, seat, "seat gone, " + r.misses() + " checks");
            case CrewSeatCheck.STAND -> {
                Vec3 at = worldPos(seat);
                if (at == null) at = lastKnown(level, seat);
                if (at == null) {
                    com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("[CREW] seat {}: ship gone, no world point known, riders kept seated", seat.seatId);
                    return;
                }
                Vec3 snap = stand(level, at.x, at.y, at.z);
                log("seat %s: ship gone and no seat came back: riders get off alive at (%.1f, %.1f, %.1f)", seat.seatId, at.x, at.y, at.z);
                eject(seat, snap != null ? snap : at);
            }
            default -> { }
        }
    }

    static void moveTo(ServerLevel level, CrewSeatEntity seat, BlockPos to) {
        BlockPos from = seat.seatPos;
        seat.bind(seat.seatId, to);
        seat.removedAt = -1;
        seat.probeUntil = -1;
        seat.teleportTo(to.getX() + 0.5, to.getY() + SEAT_ENTITY_Y, to.getZ() + 0.5);
        remember(level, seat);
        log("seat %s moved %s -> %s, riders follow (%d)", seat.seatId, from == null ? "?" : from.toShortString(), to.toShortString(),
                seat.getPassengers().size());
    }

    /** Last known world point / speed / tick, for when the ship the seat was on is gone (disassembled while moving). */
    static void remember(ServerLevel level, CrewSeatEntity seat) {
        Vec3 w = seat.seatPos != null ? blockWorld(level, seat.seatPos) : worldPos(seat);
        if (w == null) return;
        seat.lastWorld = arr(w);
        Object ship = seat.seatPos != null ? VsPhysics.shipAt(level, seat.seatPos) : null;
        seat.lastSpeed = ship == null ? 0 : VsPhysics.linearVelocity(ship).length();
        seat.lastTick = level.getGameTime();
    }

    // ------------------------------------------------------------------ getting off (card 3.2-5, r3 review B)

    /** World point beside the vehicle for a rider getting off; null = let vanilla decide (seat on the ground). */
    @Nullable
    static Vec3 dismountPoint(ServerLevel level, CrewSeatEntity seat, LivingEntity rider) {
        Vec3 v = dismountOutside(level, seat, rider);
        if (v != null || seat.seatPos == null || VsPhysics.shipAt(level, seat.seatPos) == null) return v;
        // vanilla's own dismount (a player, a rider whose seat goes away) still needs a world point: standing up at the seat
        Vec3 sw = blockWorld(level, seat.seatPos);
        return sw == null ? lastKnown(level, seat) : new Vec3(sw.x, sw.y + 0.6, sw.z);
    }

    /** A standable world point outside the vehicle's hull for {@code rider} (user 11-18), else null; as before off a ship. */
    @Nullable
    static Vec3 dismountOutside(ServerLevel level, CrewSeatEntity seat, LivingEntity rider) {
        if (seat.seatPos == null) return lastKnown(level, seat);
        Object ship = VsPhysics.shipAt(level, seat.seatPos);
        if (ship == null) {
            // on the ground: vanilla is fine; in the shipyard with the ship gone (deleted / disassembled): last known world point
            return CrewRules.inWorld(seat.getX(), seat.getZ()) ? null : lastKnown(level, seat);
        }
        Vec3 sw = blockWorld(level, seat.seatPos);
        AABB box = VsPhysics.worldBounds(ship);
        if (sw == null) return lastKnown(level, seat);
        if (box != null) {
            double[] mn = {box.minX, box.minY, box.minZ}, mx = {box.maxX, box.maxY, box.maxZ};
            double[] ap = CrewApproach.approach(mn, mx, arr(sw));
            double hw = rider.getBbWidth() / 2;
            Vec3 v = ap == null ? null : stand(level, ap[0], box.minY, ap[1]);
            if (v != null && CrewRules.outsideHull(mn, mx, v.x, v.y, v.z, hw)) return v;
            double[][] cs = CrewApproach.candidates(mn, mx);
            if (cs != null) for (double[] c : cs) {
                v = stand(level, c[0], box.minY, c[1]);
                if (v != null && CrewRules.outsideHull(mn, mx, v.x, v.y, v.z, hw)) return v;
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ landing watch (user 11-18 "下车会掉进地里")

    private static final java.util.Map<UUID, Object[]> LANDINGS = new java.util.HashMap<>();
    static final int LANDING_WATCH_TICKS = 40;

    /**
     * A crew member just put down / leaving a hull: for {@link #LANDING_WATCH_TICKS} its body is checked against the world; one
     * found inside a solid block is set on the standable ground above it and the path that put it there is logged (the cause
     * of the user's case is not reproduced yet - the log names it). Server thread.
     */
    public static void watchLanding(Entity e, String why) {
        if (e instanceof LivingEntity && !(e instanceof Player) && e.level() instanceof ServerLevel sl)
            LANDINGS.put(e.getUUID(), new Object[]{sl.getGameTime() + LANDING_WATCH_TICKS, why});
    }

    /** Server tick END. */
    static void tickLandings(net.minecraft.server.MinecraftServer server) {
        if (LANDINGS.isEmpty()) return;
        java.util.Iterator<java.util.Map.Entry<UUID, Object[]>> it = LANDINGS.entrySet().iterator();
        while (it.hasNext()) {
            java.util.Map.Entry<UUID, Object[]> en = it.next();
            Entity e = null;
            for (ServerLevel l : server.getAllLevels()) if ((e = l.getEntity(en.getKey())) != null) break;
            if (!(e instanceof LivingEntity le) || !le.isAlive() || !(le.level() instanceof ServerLevel sl)) {
                it.remove();
                continue;
            }
            if (le.isPassenger() || CrewRoutes.get(le.getUUID()) != null) continue;   // still seated / on its route: later
            BlockPos f = le.blockPosition();
            BlockState st = LoadedBlocks.state(sl, f);
            if (st != null && CrewRules.inWorld(le.getX(), le.getZ()) && !st.getCollisionShape(sl, f).isEmpty()) {
                Vec3 up = stand(sl, le.getX(), le.getY() + 1, le.getZ());
                log("%s was in the ground after '%s' at (%.2f, %.2f, %.2f) in %s%s", le.getStringUUID(), en.getValue()[1], le.getX(), le.getY(),
                        le.getZ(), st.getBlock(), up == null ? ": no standable point above" : String.format(java.util.Locale.ROOT, " -> set on (%.1f, %.1f, %.1f)", up.x, up.y, up.z));
                if (up != null) le.teleportTo(up.x, up.y, up.z);
                it.remove();
                continue;
            }
            if (sl.getGameTime() > (Long) en.getValue()[0]) it.remove();
        }
    }

    /**
     * The seat's last known world point, snapped to standable ground when possible (container real-VS spike 11-17: a player
     * put down in the shipyard after the ship was deleted lost all health there). Null only if no world point was ever known.
     */
    @Nullable
    static Vec3 lastKnown(ServerLevel level, CrewSeatEntity seat) {
        double[] w = seat.lastWorld;
        if (!CrewRules.inWorld(w)) return null;
        Vec3 v = stand(level, w[0], w[1], w[2]);
        return v != null ? v : new Vec3(w[0], w[1] + 0.6, w[2]);
    }

    /** Standable world point at (x, z) within 4 blocks of y: solid below, two clear blocks, no fluid. Loaded chunks only. */
    @Nullable
    public static Vec3 stand(ServerLevel level, double x, double y, double z) {
        if (!CrewRules.inWorld(x, z)) return null;
        BlockPos base = BlockPos.containing(x, y, z);
        for (int i = 0; i <= 8; i++) {
            int dy = (i & 1) == 0 ? i / 2 : -(i + 1) / 2;
            BlockPos feet = base.above(dy);
            BlockState below = LoadedBlocks.state(level, feet.below());
            BlockState f = LoadedBlocks.state(level, feet);
            BlockState h = LoadedBlocks.state(level, feet.above());
            if (below == null || f == null || h == null) continue;
            boolean solid = below.isFaceSturdy(level, feet.below(), Direction.UP);
            boolean clear = f.getCollisionShape(level, feet).isEmpty() && h.getCollisionShape(level, feet.above()).isEmpty()
                    && f.getFluidState().isEmpty() && h.getFluidState().isEmpty();
            if (solid && clear) return new Vec3(x, feet.getY(), z);
        }
        return null;
    }

    public static void log(String fmt, Object... args) {
        com.yourname.radaraddon.RadarAddonMod.LOGGER.info("[CREW] " + String.format(fmt, args));
    }

    @Nullable
    public static UUID seatIdAt(ServerLevel level, BlockPos pos) {
        return seatIdOf(ExistingBlockEntities.get(level, pos));
    }
}
