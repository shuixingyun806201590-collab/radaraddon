package com.yourname.radaraddon.para;

import com.yourname.radaraddon.crew.CrewSeatEntity;
import com.yourname.radaraddon.crew.CrewSeats;
import com.yourname.radaraddon.parachute.ParachuteEntity;
import com.yourname.radaraddon.parachute.ParachuteLandEvent;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.LoadedBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * PA-3 (card 3.1 / 3.8): the landing gather. Each jumper out of a plane's door (and each one whose pack was pulled when the
 * plane vanished, K4) joins his stick's gather: on LANDED he rolls and gathers his canopy on the spot ({@link ParaJumpPoses}
 * ticks, synced {@link ParaJumpAct}), then jogs to his slot round the rally point - where the first of the stick (or an owner
 * who jumped with it) came down on flat ground - in legs, climbing walls 2..4 high ({@link ParaClimb}), never teleported. When
 * all are at their slots, lost (no way there) or dead, each follows his owner if the owner jumped with them, else stands by.
 * Counters only run on entity-ticking ticks; a stick nobody of which is ticked for RALLY_KEEP closes. Memory only (members
 * save IDLE). Server tick END, after {@link ParaJumps#tickEnd}. Top-level.
 */
public final class ParaRally {
    private static final Map<Long, ParaRallyStick> STICKS = new LinkedHashMap<>();
    private static final Map<UUID, Long> OF = new HashMap<>();
    private static long nextId = 1;
    static final int SWEEP_EVERY = 20;

    private ParaRally() {}

    // ------------------------------------------------------------------ joining

    /** A jumper out of the door of plan {@code p} (ParaJumps.jump): into the plan's stick (made on the first). */
    public static void jumped(ServerLevel level, ParaJumpPlan p, ParatrooperEntity t, @Nullable Object ship, long now) {
        ParaRallyStick s = p.rallyId > 0 ? STICKS.get(p.rallyId) : null;
        if (s == null) {
            Vec3 v = ship == null ? Vec3.ZERO : VsPhysics.linearVelocity(ship);
            s = new ParaRallyStick(nextId++, level.dimension(), p.shipId, now, yaw(v));
            s.expected = p.n;
            STICKS.put(s.id, s);
            p.rallyId = s.id;
        }
        join(level, s, t);
    }

    /** Card re-review R4: a pack pulled when the plane vanished (K4) - his own stick, his owner, his own drift as the track. */
    public static void pulled(ServerLevel level, ParatrooperEntity t) {
        if (OF.containsKey(t.getUUID())) return;
        ParaRallyStick s = new ParaRallyStick(nextId++, level.dimension(), 0, level.getGameTime(), yaw(t.getDeltaMovement()));
        STICKS.put(s.id, s);
        join(level, s, t);
        ParaJumps.log("%s joins gather %d of his own (pack pulled, no plane)", t.getStringUUID(), s.id);
    }

    static void join(ServerLevel level, ParaRallyStick s, ParatrooperEntity t) {
        UUID owner = t.owner() == null ? t.getUUID() : t.owner();
        ParaRallyMember m = new ParaRallyMember(t.getUUID(), owner);
        s.members.put(t.getUUID(), m);
        if (t.owner() != null) s.owners.add(t.owner());
        OF.put(t.getUUID(), s.id);
        if (s.rally != null) assignSlot(level, s, m);                          // out of the door after the first came down
    }

    static double yaw(Vec3 v) {
        return v.horizontalDistanceSqr() < 1.0e-6 ? 0 : Math.atan2(-v.x, v.z);
    }

    // ------------------------------------------------------------------ landing

    /** ParachuteLandEvent (LANDED / CUT) for a paratrooper of a stick, or an owner of one (card 3.1, M5: his own position). */
    public static void landed(ParachuteLandEvent e) {
        UUID u = e.jumperId != null ? e.jumperId : e.jumper == null ? null : e.jumper.getUUID();
        if (u == null || !(e.chute.level() instanceof ServerLevel level)) return;
        long now = level.getGameTime();
        Long sid = OF.get(u);
        ParaRallyStick s0 = sid == null ? null : STICKS.get(sid);
        ParaRallyMember m0 = s0 == null ? null : s0.members.get(u);
        if (s0 != null && m0 != null && m0.phase == ParaRallyRules.AIR) {
            ParaRallyStick s = s0;
            ParaRallyMember m = m0;
            boolean known = e.jumper != null, alive = e.jumper != null && e.jumper.isAlive();
            int what = ParaRallyRules.onLanding(known, alive, e.outcome == ParachuteEntity.LANDED);
            if (what == ParaRallyRules.LAND_DEAD || known && !(e.jumper instanceof ParatrooperEntity)) {
                m.phase = ParaRallyRules.DEAD;
                return;
            }
            if (what == ParaRallyRules.LAND_WAIT) {
                m.cut = true;                                            // no roll: he waits to be on the ground (step() finds him)
                return;
            }
            ParatrooperEntity t = (ParatrooperEntity) e.jumper;
            land(level, s, m, t, now);
            m.phase = ParaRallyRules.ROLL;
            m.since = now;
            t.getNavigation().stop();
            t.setDeltaMovement(0, t.getDeltaMovement().y, 0);             // M7: no slide out of the roll
            t.setJumpAct(ParaJumpAct.LAND_ROLL);
            tryRally(level, s);
            return;
        }
        if (e.jumper instanceof ServerPlayer p && e.outcome == ParachuteEntity.LANDED) {
            for (ParaRallyStick s : STICKS.values()) {
                if (!s.owners.contains(u) || !s.dim.equals(level.dimension())) continue;
                if (!ParaRallyRules.ownerCounts(now, s.firstExitAt, s.doneAt)) continue;
                s.ownerLandedAt.put(u, now);
                s.ownerLandedPos.put(u, p.position());
                s.ownerLandedFlat.put(u, flatAt(level, p.position()));
                if (s.doneAt < 0) {                                          // user 11-18: he jumped -> his point is the rally point
                    if (s.ownerJumped == null) ownerJumps(level, s, u);
                    if (u.equals(s.ownerJumped) && !s.ownerRally && ParaRallyRules.ownerRallyNow(s.ownerLandedFlat.get(u), 0))
                        setOwnerRally(level, s, p.position(), u, "came down on flat ground");
                }
                ParaJumps.log("owner %s down with gather %d at (%.1f, %.1f, %.1f)%s", p.getGameProfile().getName(), s.id, p.getX(), p.getY(), p.getZ(),
                        s.doneAt >= 0 ? " - after it closed: his men follow him" : "");
                if (s.doneAt >= 0) {
                    for (ParaRallyMember m : s.members.values()) {
                        if (!u.equals(m.owner) || !(level.getEntity(m.id) instanceof ParatrooperEntity t) || t.paraState() != ParatrooperEntity.IDLE) continue;
                        t.setParaState(ParatrooperEntity.FOLLOW);
                    }
                } else {
                    tryRally(level, s);
                }
            }
        }
    }

    static void land(ServerLevel level, ParaRallyStick s, ParaRallyMember m, ParatrooperEntity t, long now) {
        m.landedAt = now;
        m.landX = t.getX();
        m.landY = t.getY();
        m.landZ = t.getZ();
        m.landFlat = flatAt(level, t.position());
        ParaJumps.log("%s down at (%.1f, %.1f, %.1f) - %s ground (gather %d)", t.getStringUUID(), m.landX, m.landY, m.landZ, m.landFlat ? "flat" : "not flat", s.id);
    }

    /** Card 3.8 H2: flat ground at this point (read-only, loaded chunks; unloaded = not flat). */
    static boolean flatAt(ServerLevel level, Vec3 p) {
        if (!ParaRules.inWorld(p.x, p.z)) return false;
        BlockPos feet = BlockPos.containing(p.x, p.y + 0.01, p.z), below = feet.below();
        BlockState b = LoadedBlocks.state(level, below), f = LoadedBlocks.state(level, feet);
        if (b == null || f == null) return false;
        boolean solid = b.isFaceSturdy(level, below, Direction.UP);
        boolean liquid = !f.getFluidState().isEmpty() || !b.getFluidState().isEmpty();
        boolean leaves = b.is(BlockTags.LEAVES);
        int noLeaves = LoadedBlocks.height(level, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, feet.getX(), feet.getZ());
        if (noLeaves == LoadedBlocks.NOT_LOADED) return false;
        int[] around = new int[8];
        int i = 0;
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            if (dx == 0 && dz == 0) continue;
            int y = LoadedBlocks.height(level, Heightmap.Types.MOTION_BLOCKING, feet.getX() + dx, feet.getZ() + dz);
            if (y == LoadedBlocks.NOT_LOADED) return false;
            around[i++] = y;
        }
        return ParaRallyRules.flat(solid, liquid, leaves, feet.getY(), noLeaves, around);
    }

    /** The rally point, once a flat-ground lander (or owner) is known; then every member's slot (M6: one he can stand on). */
    static void tryRally(ServerLevel level, ParaRallyStick s) {
        if (s.rally != null || ParaRallyRules.rallyFrom(s.ownerJumped != null) == ParaRallyRules.RALLY_OWNER) return;   // user 11-18
        List<UUID> who = new ArrayList<>();
        List<Vec3> where = new ArrayList<>();
        List<Boolean> alive = new ArrayList<>(), flat = new ArrayList<>();
        List<Long> at = new ArrayList<>();
        for (ParaRallyMember m : s.members.values()) {
            who.add(m.id);
            where.add(new Vec3(m.landX, m.landY, m.landZ));
            alive.add(m.phase != ParaRallyRules.DEAD && m.phase != ParaRallyRules.GONE && level.getEntity(m.id) instanceof ParatrooperEntity t && t.isAlive());
            flat.add(m.landFlat);
            at.add(m.landedAt);
        }
        for (Map.Entry<UUID, Long> en : s.ownerLandedAt.entrySet()) {
            who.add(en.getKey());
            where.add(s.ownerLandedPos.get(en.getKey()));
            alive.add(true);
            flat.add(s.ownerLandedFlat.getOrDefault(en.getKey(), false));
            at.add(en.getValue());
        }
        int k = ParaRallyRules.pickRally(toB(alive), toB(flat), toL(at));
        if (k >= 0) setRally(level, s, where.get(k), who.get(k));
    }

    static void setRally(ServerLevel level, ParaRallyStick s, Vec3 p, UUID by) {
        s.rally = p;
        s.rallyBy = by;
        s.ring = ParaRallyRules.ringSize(s.expected, s.members.size());
        s.nextSlot = 0;
        for (ParaRallyMember m : s.members.values()) assignSlot(level, s, m);
        ParaJumps.log("gather %d: rally point (%.1f, %.1f, %.1f) where %s came down; %d slots for %d members so far", s.id, p.x, p.y, p.z, by, s.ring,
                s.members.size());
    }

    /**
     * User 11-18: the owner jumped with this stick. A rally point already taken from a trooper's landing is dropped (slots
     * cleared, those at their slot walk again); until the owner's own point is fixed the ones down walk towards him.
     */
    static void ownerJumps(ServerLevel level, ParaRallyStick s, UUID owner) {
        s.ownerJumped = owner;
        s.ownerSteady = 0;
        s.ownerGone = 0;
        s.ownerUnsteady = 0;
        if (s.rally != null) {
            ParaJumps.log("gather %d: the owner %s jumped - the rally point (%.1f, %.1f, %.1f) from %s is dropped, it will be where he comes down",
                    s.id, owner, s.rally.x, s.rally.y, s.rally.z, s.rallyBy);
            s.rally = null;
            s.rallyBy = null;
        } else {
            ParaJumps.log("gather %d: the owner %s jumped - the rally point will be where he comes down", s.id, owner);
        }
        for (ParaRallyMember m : s.members.values()) {
            m.slotSet = false;
            m.best = Double.MAX_VALUE;
            m.sinceProgress = 0;
            if (m.phase == ParaRallyRules.AT) m.phase = ParaRallyRules.MOVE;
        }
    }

    /** User 11-18: the owner's point (flat landing, or where he first stood steady) is the rally point; slots round it. */
    static void setOwnerRally(ServerLevel level, ParaRallyStick s, Vec3 p, UUID owner, String why) {
        s.ownerRally = true;
        ParaJumps.log("gather %d: the owner %s %s at (%.1f, %.1f, %.1f) - the rally point", s.id, owner, why, p.x, p.y, p.z);
        for (ParaRallyMember m : s.members.values()) {
            m.best = Double.MAX_VALUE;
            m.sinceProgress = 0;
        }
        setRally(level, s, p, owner);
    }

    /**
     * User 11-18, every tick of an open gather: the owner seen under a canopy after the first exit has jumped; once down, his
     * steady count (on the ground, out of liquid, on flat ground) fixes his point; gone for OWNER_GONE_TICKS -> the first flat
     * lander again.
     */
    static void ownerTick(ServerLevel level, ParaRallyStick s, long now) {
        if (s.ownerRally) return;
        if (s.ownerJumped == null) {
            if (now < s.firstExitAt) return;
            for (UUID o : s.owners) {
                ServerPlayer p = level.getServer().getPlayerList().getPlayer(o);
                if (p != null && p.level() == level && p.getVehicle() instanceof ParachuteEntity) {
                    ownerJumps(level, s, o);
                    break;
                }
            }
            return;
        }
        ServerPlayer p = level.getServer().getPlayerList().getPlayer(s.ownerJumped);
        if (p == null || !p.isAlive() || p.level() != level) {
            if (++s.ownerGone > ParaRallyRules.OWNER_GONE_TICKS) {
                ParaJumps.log("gather %d: the owner %s who jumped is gone for %d t - back to the first lander on flat ground", s.id, s.ownerJumped, s.ownerGone);
                s.ownerJumped = null;
                s.ownerGone = 0;
                tryRally(level, s);
            }
            return;
        }
        s.ownerGone = 0;
        boolean down = !p.isPassenger() && p.onGround();
        s.ownerSteady = ParaRallyRules.steady(s.ownerSteady, down, p.isInWater() || p.isInLava(), down && flatAt(level, p.position()));
        if (ParaRallyRules.ownerRallyNow(false, s.ownerSteady)) {
            setOwnerRally(level, s, p.position(), p.getUUID(), "stood steady " + s.ownerSteady + " t");
            return;
        }
        // code review 8.5 N2: never steady (deck, slope, water, mount) -> his point where he is now, so the gather closes
        s.ownerUnsteady = ParaRallyRules.unsteady(s.ownerUnsteady, p.getVehicle() instanceof ParachuteEntity, level.isPositionEntityTicking(p.blockPosition()));
        if (ParaRallyRules.ownerGiveUp(s.ownerUnsteady)) {
            Vec3 at = CrewSeats.stand(level, p.getX(), p.getY(), p.getZ());
            setOwnerRally(level, s, at != null ? at : p.position(), p.getUUID(), "never stood steady in " + s.ownerUnsteady + " t (taken where he is" + (at != null ? ", a spot to stand on" : "") + ")");
        }
    }

    /** The next slot of the ring (M6: one he can stand on, else the next angle, else the rally point itself). */
    static void assignSlot(ServerLevel level, ParaRallyStick s, ParaRallyMember m) {
        Vec3 p = s.rally, slot = null;
        int n = s.ring, k = s.nextSlot++;
        for (int j = 0; k < n && j < n && slot == null; j++) {
            double[] xz = ParaRallyRules.slot((k + j) % n, n, p.x, p.z, s.trackYaw);
            slot = CrewSeats.stand(level, xz[0], p.y, xz[1]);
        }
        if (slot == null) {
            slot = p;
            ParaJumps.log("gather %d: %s gets the rally point itself (slot %d of %d: none to stand on)", s.id, m.id, k, n);
        }
        m.slotX = slot.x;
        m.slotY = slot.y;
        m.slotZ = slot.z;
        m.slotSet = true;
    }

    static boolean[] toB(List<Boolean> l) {
        boolean[] a = new boolean[l.size()];
        for (int i = 0; i < a.length; i++) a[i] = l.get(i);
        return a;
    }

    static long[] toL(List<Long> l) {
        long[] a = new long[l.size()];
        for (int i = 0; i < a.length; i++) a[i] = l.get(i);
        return a;
    }

    // ------------------------------------------------------------------ the tick

    public static void tickEnd(MinecraftServer server) {
        ParaClimb.tickAll(server);
        for (Iterator<ParaRallyStick> it = STICKS.values().iterator(); it.hasNext(); ) {
            ParaRallyStick s = it.next();
            ServerLevel level = server.getLevel(s.dim);
            if (level == null) continue;
            long now = level.getGameTime();
            if (s.doneAt >= 0) {
                if (now - s.doneAt > ParaRallyRules.RALLY_KEEP) {
                    for (UUID u : s.members.keySet()) OF.remove(u);
                    it.remove();
                }
                continue;
            }
            ownerTick(level, s, now);                                                 // user 11-18
            boolean anyAir = false;
            for (ParaRallyMember m : s.members.values()) {
                step(level, s, m, now);
                if (m.phase == ParaRallyRules.AIR) anyAir = true;
            }
            if (s.rally == null && !anyAir && s.ownerJumped == null) fallbackRally(level, s, now);   // H3-1 (not while the owner's point is pending)
            if (ParaRallyRules.done(s.phases())) finish(level, s, now);
            else if (ParaRallyRules.stale(s.lastTicked, now)) {                      // H3-3
                ParaJumps.log("gather %d closed: nobody of it ticked for %d t (they stand by where they are)", s.id, ParaRallyRules.RALLY_KEEP);
                for (UUID u : s.members.keySet()) OF.remove(u);
                it.remove();
            }
        }
        if (server.getTickCount() % SWEEP_EVERY == 0) sweep(server);
    }

    static void step(ServerLevel level, ParaRallyStick s, ParaRallyMember m, long now) {
        if (ParaRallyRules.terminal(m.phase)) return;
        Entity e = level.getEntity(m.id);
        if (e == null) return;                                                       // not loaded: paused (H3-3)
        if (!(e instanceof ParatrooperEntity t) || !t.isAlive()) {
            m.phase = ParaRallyRules.DEAD;
            return;
        }
        if (ParaBoarding.has(m.id) || t.isPassenger() && !(t.getVehicle() instanceof ParachuteEntity)) {
            m.phase = ParaRallyRules.GONE;                                           // boarded again / seated: he left the gather
            return;
        }
        if (!level.isPositionEntityTicking(t.blockPosition())) return;               // H3-2: nothing counts while not ticked
        s.lastTicked = now;
        switch (m.phase) {
            case ParaRallyRules.AIR -> {
                boolean down = !(t.getVehicle() instanceof ParachuteEntity) && t.onGround() && (m.cut || !ParaJumps.jumping(m.id));
                if (down) {
                    land(level, s, m, t, now);
                    m.phase = ParaRallyRules.MOVE;                                   // cut away / let go: no roll
                    tryRally(level, s);
                } else if ((m.cut || !ParaJumps.jumping(m.id)) && !(t.getVehicle() instanceof ParachuteEntity) && ++m.airTicked > ParaRallyRules.CUT_WAIT) {
                    lose(level, s, m, t, "never got down on the ground");
                }
            }
            case ParaRallyRules.ROLL -> {
                t.getNavigation().stop();
                if (now - m.since >= ParaJumpPoses.LAND_ROLL_TICKS) {
                    m.phase = ParaRallyRules.GATHER;
                    m.since = now;
                    t.setJumpAct(ParaJumpAct.GATHER);
                }
            }
            case ParaRallyRules.GATHER -> {
                t.getNavigation().stop();
                if (now - m.since >= ParaJumpPoses.GATHER_TICKS) {
                    m.phase = ParaRallyRules.MOVE;
                    t.setJumpAct(ParaJumpAct.NONE);
                }
            }
            case ParaRallyRules.MOVE -> move(level, s, m, t, now);
            default -> { }
        }
    }

    static void move(ServerLevel level, ParaRallyStick s, ParaRallyMember m, ParatrooperEntity t, long now) {
        // user 11-18: no slot yet but the owner jumped -> towards the owner (stops OWNER_NEAR from him); else he waits
        boolean toOwner = !m.slotSet;
        double tx, ty, tz;
        if (toOwner) {
            ServerPlayer p = s.ownerJumped == null ? null : level.getServer().getPlayerList().getPlayer(s.ownerJumped);
            if (p == null || p.level() != level || !p.isAlive()) return;             // no rally point yet: he waits
            tx = p.getX();
            ty = p.getY();
            tz = p.getZ();
        } else {
            tx = m.slotX;
            ty = m.slotY;
            tz = m.slotZ;
        }
        if (!ParaRules.inWorld(t.getX(), t.getZ())) {
            lose(level, s, m, t, "on a ship");
            return;
        }
        int climb = ParaClimb.takeResult(m.id);
        if (climb == ParaClimb.FAILED) {
            lose(level, s, m, t, "could not climb out");
            return;
        }
        if (ParaClimb.climbing(m.id)) return;                                        // R3: the walk and its clocks wait
        double d = Math.hypot(tx - t.getX(), tz - t.getZ());
        if (toOwner && d <= ParaRallyRules.OWNER_NEAR) {                             // near the owner: wait for his point
            t.getNavigation().stop();
            m.best = Double.MAX_VALUE;
            m.sinceProgress = 0;
            return;
        }
        if (!toOwner && ParaRallyRules.arrived(d)) {
            m.phase = ParaRallyRules.AT;
            t.getNavigation().stop();
            float yaw = (float) Math.toDegrees(s.trackYaw);
            t.setYRot(yaw);
            t.setYBodyRot(yaw);
            t.setYHeadRot(yaw);
            return;
        }
        if (ParaRallyRules.improved(m.best, d)) {
            m.best = d;
            m.sinceProgress = 0;
        } else {
            m.sinceProgress++;
        }
        if (ParaRallyRules.stuck(m.sinceProgress)) {
            lose(level, s, m, t, toOwner ? "no way to his owner" : "no way to his slot");
            return;
        }
        if (m.sinceProgress >= ParaRallyRules.CLIMB_AFTER) {
            if (m.sinceProgress % 10 == 0 && ParaClimb.tryStart(level, t, tx, tz)) return;
            if (ParaClimb.swimTo(t, tx, tz)) return;                              // in water: on to the bank, then climb
        }
        if (!toOwner && ParaRallyRules.finalApproach(d)) {                           // straight at the slot, not to its block's centre
            t.getNavigation().stop();
            t.getMoveControl().setWantedPosition(m.slotX, m.slotY, m.slotZ, ParaRallyRules.JOG);
            return;
        }
        if (now < m.nextMove && t.getNavigation().isInProgress()) return;
        m.nextMove = now + ParaRallyRules.MOVE_EVERY;
        double[] l = ParaRallyRules.leg(t.getX(), t.getZ(), tx, tz);
        double y = l[0] == tx && l[1] == tz && !toOwner ? ty : groundY(level, l[0], l[1], t.getY());
        t.getNavigation().moveTo(l[0], y, l[1], ParaRallyRules.JOG);
    }

    /** Ground under (x, z) (heightmap without leaves, loaded chunks only); else the given y. */
    static double groundY(ServerLevel level, double x, double z, double fallback) {
        int y = LoadedBlocks.height(level, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z));
        return y == LoadedBlocks.NOT_LOADED ? fallback : y;
    }

    static void lose(ServerLevel level, ParaRallyStick s, ParaRallyMember m, ParatrooperEntity t, String why) {
        m.phase = ParaRallyRules.LOST;
        t.getNavigation().stop();
        ParaClimb.forget(m.id);
        t.setJumpAct(ParaJumpAct.NONE);
        ParaBoarding.tell(level, m.owner, "para.radaraddon.rally.lost", t.getDisplayName(), (int) Math.floor(t.getX()), (int) Math.floor(t.getY()), (int) Math.floor(t.getZ()));
        ParaJumps.log("%s LOST in gather %d (%s) at (%.1f, %.1f, %.1f)", t.getStringUUID(), s.id, why, t.getX(), t.getY(), t.getZ());
    }

    /** H3-1: everyone down and still no rally point - from where the members stand now; else they all stand by. */
    static void fallbackRally(ServerLevel level, ParaRallyStick s, long now) {
        List<ParaRallyMember> ms = new ArrayList<>(s.members.values());
        boolean[] alive = new boolean[ms.size()], flat = new boolean[ms.size()];
        long[] at = new long[ms.size()];
        Vec3[] pos = new Vec3[ms.size()];
        for (int i = 0; i < ms.size(); i++) {
            ParaRallyMember m = ms.get(i);
            Entity e = level.getEntity(m.id);
            at[i] = m.landedAt;
            if (e instanceof ParatrooperEntity t && t.isAlive() && !ParaRallyRules.terminal(m.phase)) {
                alive[i] = true;
                pos[i] = t.position();
                flat[i] = flatAt(level, pos[i]);
            }
        }
        int k = ParaRallyRules.pickRally(alive, flat, at);
        if (k >= 0) {
            ParaJumps.log("gather %d: no flat landing - rally point from where %s stands now", s.id, ms.get(k).id);
            setRally(level, s, pos[k], ms.get(k).id);
            return;
        }
        for (ParaRallyMember m : ms) {
            if (ParaRallyRules.terminal(m.phase) || m.phase == ParaRallyRules.ROLL || m.phase == ParaRallyRules.GATHER) continue;
            if (level.getEntity(m.id) instanceof ParatrooperEntity t) lose(level, s, m, t, "no flat ground for a rally point");
        }
    }

    static void finish(ServerLevel level, ParaRallyStick s, long now) {
        s.doneAt = now;
        int at = 0, lost = 0, dead = 0, follow = 0;
        for (ParaRallyMember m : s.members.values()) {
            switch (m.phase) {
                case ParaRallyRules.AT -> at++;
                case ParaRallyRules.LOST -> lost++;
                case ParaRallyRules.DEAD -> dead++;
                default -> { }
            }
            if (m.phase != ParaRallyRules.AT && m.phase != ParaRallyRules.LOST) continue;
            if (!(level.getEntity(m.id) instanceof ParatrooperEntity t)) continue;
            boolean withOwner = ParaRallyRules.ownerCounts(s.ownerLandedAt.getOrDefault(m.owner, Long.MIN_VALUE), s.firstExitAt, -1);
            t.setParaState(withOwner ? ParatrooperEntity.FOLLOW : ParatrooperEntity.IDLE);
            if (withOwner) follow++;
        }
        for (UUID o : s.owners) ParaBoarding.tell(level, o, "para.radaraddon.rally.done", at, lost, dead,
                net.minecraft.network.chat.Component.translatable(follow > 0 ? "para.radaraddon.rally.following" : "para.radaraddon.rally.standing_by"));
        ParaJumps.log("gather %d done: at %d, lost %d, dead %d, %d follow their owner; %s", s.id, at, lost, dead, follow, s);
    }

    // ------------------------------------------------------------------ sweep / wake / queries

    /** Every SWEEP_EVERY ticks over the loaded paratroopers: M2 JUMP_ACT left over -> NONE; an IDLE one wakes for his owner. */
    static void sweep(MinecraftServer server) {
        if (ParaContent.PARATROOPER == null) return;
        for (ServerLevel level : server.getAllLevels()) {
            for (ParatrooperEntity t : level.getEntities(ParaContent.PARATROOPER, Entity::isAlive)) {
                UUID u = t.getUUID();
                ParaOrder o = ParaBoarding.get(u);
                ParaRallyMember m = member(u);
                boolean rollOrGather = m != null && (m.phase == ParaRallyRules.ROLL || m.phase == ParaRallyRules.GATHER);
                byte now = ParaRallyRules.sweep(t.jumpAct(), o != null && o.jump, t.getVehicle() instanceof ParaCarrierEntity, rollOrGather, ParaClimb.climbing(u));
                if (now != t.jumpAct()) {
                    ParaJumps.log("%s jump act %d swept to %d", t.getStringUUID(), t.jumpAct(), now);
                    t.setJumpAct(now);
                }
                if (t.owner() == null || t.isPassenger()) continue;
                ServerPlayer p = server.getPlayerList().getPlayer(t.owner());
                if (p == null || p.level() != level) continue;
                Vec3 w = CrewSeats.worldPos(p);
                boolean onFoot = !p.isPassenger() && p.onGround() && w != null && ParaRules.inWorld(w.x, w.z);
                if (ParaRallyRules.wake(t.paraState() == ParatrooperEntity.IDLE, busy(u), onFoot, w == null ? Double.MAX_VALUE : w.distanceTo(t.position()))) {
                    t.setParaState(ParatrooperEntity.FOLLOW);
                    ParaJumps.log("%s wakes: his owner is here on foot", t.getStringUUID());
                }
            }
        }
    }

    @Nullable
    static ParaRallyMember member(UUID u) {
        Long sid = OF.get(u);
        ParaRallyStick s = sid == null ? null : STICKS.get(sid);
        return s == null ? null : s.members.get(u);
    }

    /** In a gather that has not closed (the follow goal, wake and {@code follow} leave him alone). */
    public static boolean busy(UUID u) {
        Long sid = OF.get(u);
        ParaRallyStick s = sid == null ? null : STICKS.get(sid);
        return s != null && s.doneAt < 0 && s.members.containsKey(u);
    }

    /** Tests / status: the phase of a gathering paratrooper, -1 if none. */
    public static int phaseOf(UUID u) {
        ParaRallyMember m = member(u);
        return m == null ? -1 : m.phase;
    }

    /** Tests / status: the rally point of a paratrooper's gather, null if none yet. */
    @Nullable
    public static Vec3 rallyOf(UUID u) {
        Long sid = OF.get(u);
        ParaRallyStick s = sid == null ? null : STICKS.get(sid);
        return s == null ? null : s.rally;
    }

    /** Tests / status: a paratrooper's slot, null if none yet. */
    @Nullable
    public static Vec3 slotOf(UUID u) {
        ParaRallyMember m = member(u);
        return m == null || !m.slotSet ? null : new Vec3(m.slotX, m.slotY, m.slotZ);
    }

    /** Death: the member stays, marked DEAD (L2: the head count keeps him). */
    public static void forget(UUID u) {
        ParaRallyMember m = member(u);
        if (m != null && !ParaRallyRules.terminal(m.phase)) m.phase = ParaRallyRules.DEAD;
        ParaClimb.forget(u);
    }

    public static List<String> describe() {
        List<String> out = new ArrayList<>();
        for (ParaRallyStick s : STICKS.values()) out.add(s.toString());
        return out;
    }

    public static void clear() {
        STICKS.clear();
        OF.clear();
        ParaClimb.clear();
    }
}
