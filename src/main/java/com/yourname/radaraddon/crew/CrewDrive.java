package com.yourname.radaraddon.crew;

import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * CREW-P2 (card 3.1): a player in any of our crew seats drives the vehicle through its driver - W / S, A / D, space = brake,
 * read from the vanilla rider-input packet (no new packet). Server tick END: for every vehicle with a seated player, pick the
 * one whose keys count ({@link CrewDriveRules#pick}), check the driver's seat holds a living driver and no AI core drives the
 * ship ({@link CrewDriveRules#decide}), ramp the intent and hand it to the back end. When driving stops (player off the seat,
 * logged out, dead; the driver killed; no driver; an AI core) the vehicle is parked once (TK-018 #7). Sessions are by ship id,
 * memory only, dropped when the ship is deleted / pooled (TK-018 #1). Top-level.
 */
public final class CrewDrive {
    private CrewDrive() {}

    static final class Session {
        CrewDriveIntent intent = CrewDriveIntent.ZERO;
        boolean driving;
        final CrewDriveLease lease = new CrewDriveLease();
        UUID request;
        @Nullable UUID controller;
        @Nullable Direction forward;
        long lastWarn = Long.MIN_VALUE / 4;                         // "never" without overflowing now - lastWarn
        long seen;
        @Nullable ServerLevel level;
        @Nullable Object ship;
    }

    private static volatile CrewDriveBackend backend = CrewDriveBackend.NONE;
    private static final Map<Long, Session> SESSIONS = new HashMap<>();
    private static final Map<UUID, Long> SEATED_SINCE = new HashMap<>();
    static final long WARN_TICKS = 40;

    public static void setBackend(CrewDriveBackend b) {
        backend = b == null ? CrewDriveBackend.NONE : b;
        CrewSeats.log("drive back end: %s", backend == CrewDriveBackend.NONE ? "none" : backend.getClass().getSimpleName());
    }

    public static CrewDriveBackend backend() {
        return backend;
    }

    record Cand(ServerPlayer player, ServerLevel level, Object ship, BlockPos seat, int role, long since) {}

    public static void tickEnd(MinecraftServer server) {
        long now = server.overworld().getGameTime();
        Map<Long, List<Cand>> byShip = new HashMap<>();
        Set<UUID> seated = new HashSet<>();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (!p.isAlive() || !(p.getVehicle() instanceof CrewSeatEntity se) || se.seatPos() == null) continue;
            ServerLevel l = p.serverLevel();
            Object ship = VsPhysics.shipAt(l, se.seatPos());
            if (ship == null) continue;                                  // a seat on the ground drives nothing
            if (!l.hasChunkAt(se.seatPos())) continue;
            CrewVehicle v = CrewVehicleData.get(server).live.get(VsPhysics.shipId(ship));
            if (v != null && (!v.commissioned || !v.member(p.getUUID()))) continue;
            BlockState s = l.getBlockState(se.seatPos());
            int role = s.getBlock() instanceof CrewSeatBlock b ? b.role() : CrewSeatAssign.ROLE_OTHER;
            if (role == CrewSeatAssign.ROLE_OTHER && v == null) continue;
            seated.add(p.getUUID());
            long since = SEATED_SINCE.computeIfAbsent(p.getUUID(), k -> now);
            byShip.computeIfAbsent(VsPhysics.shipId(ship), k -> new ArrayList<>()).add(new Cand(p, l, ship, se.seatPos(), role, since));
        }
        SEATED_SINCE.keySet().retainAll(seated);
        for (Map.Entry<Long, List<Cand>> en : byShip.entrySet()) step(en.getKey(), en.getValue(), now);
        // vehicles nobody drives any more (the player got off, logged out, died): park once and forget
        SESSIONS.entrySet().removeIf(en -> {
            if (byShip.containsKey(en.getKey())) return false;
            if (com.yourname.radaraddon.tank.TankSeatSessions.driving(en.getKey())) return true;
            stop(en.getKey(), en.getValue(), now, "no player in a crew seat");
            return true;
        });
    }

    static boolean request(ServerPlayer p, long id) {
        Session s = SESSIONS.get(id);
        if (s == null || s.request != null || !(p.getVehicle() instanceof CrewSeatEntity se) || se.seatPos() == null
                || VsPhysics.shipId(VsPhysics.shipAt(p.serverLevel(), se.seatPos())) != id) return false;
        s.request = p.getUUID();
        return true;
    }
    static UUID controller(long id) {
        Session s = SESSIONS.get(id);
        return s != null && s.driving ? s.controller : null;
    }
    static void leave(UUID who) {
        for (Session s : SESSIONS.values()) {
            if (who.equals(s.lease.temporary)) s.lease.temporary = null;
            if (who.equals(s.request)) s.request = null;
        }
    }

    private static void step(long shipId, List<Cand> cands, long now) {
        if (com.yourname.radaraddon.tank.TankSeatSessions.driving(shipId)) {
            SESSIONS.remove(shipId);
            return;
        }
        int[] ranks = new int[cands.size()];
        long[] since = new long[cands.size()];
        for (int i = 0; i < ranks.length; i++) {
            ranks[i] = CrewDriveRules.controlRank(cands.get(i).role());
            since[i] = cands.get(i).since();
        }
        Cand c = cands.get(CrewDriveRules.pick(ranks, since));
        Session s = SESSIONS.computeIfAbsent(shipId, k -> new Session());
        Set<UUID> aboard = new HashSet<>();
        for (Cand candidate : cands) aboard.add(candidate.player().getUUID());
        UUID winner = c.player().getUUID();
        UUID chosen = s.lease.choose(c.role() == CrewSeatAssign.ROLE_DRIVER ? winner : null,
                c.role() == CrewSeatAssign.ROLE_COMMANDER ? winner : null, aboard, s.request);
        for (Cand row : cands) {
            if (row.player().getUUID().equals(chosen)) c = row;
            if (row.player().getUUID().equals(s.request)) row.player().displayClientMessage(Component.literal(
                    s.request.equals(chosen) ? "已选择驾驶席输入" : "驾驶权由当前驾驶员或车长保留"), true);
        }
        s.request = null;
        if (chosen == null) {
            stop(shipId, s, now, "awaiting explicit takeover");
            s.controller = null;
            return;
        }
        s.seen = now;
        s.level = c.level();
        s.ship = c.ship();
        if (s.controller == null || !s.controller.equals(c.player().getUUID())) {
            s.controller = c.player().getUUID();
            s.lease.stopped = 0;
            s.intent = CrewDriveIntent.ZERO;
            CrewSeats.log("drive ship %d: %s has the keys (seat role %d)", shipId, c.player().getGameProfile().getName(), c.role());
        }
        @Nullable Direction fwd = driverFacing(c.level(), c.seat());
        boolean driver = fwd != null;
        CrewDriveBackend b = backend;
        if (com.yourname.radaraddon.limb.LimbDrive.drives(shipId) || com.yourname.radaraddon.limb.LimbCoreWalkers.navigating(shipId)) {
            if (s.driving) stop(shipId, s, now, "walker controls");
            s.intent = CrewDriveIntent.ZERO;
            return;
        }
        int verdict = CrewDriveRules.decide(b.aiCore(c.level(), c.ship()), driver);
        ServerPlayer p = c.player();
        boolean keys = p.zza != 0 || p.xxa != 0 || jumping(p);
        if (verdict != CrewDriveRules.DRIVE) {
            if (s.driving) stop(shipId, s, now, verdict == CrewDriveRules.AI_CORE ? "an AI core drives this vehicle" : "no driver");
            s.intent = CrewDriveIntent.ZERO;
            if (keys && now - s.lastWarn >= WARN_TICKS) {
                s.lastWarn = now;
                CrewSeats.log("drive ship %d: keys pressed but %s - told %s", shipId, verdict == CrewDriveRules.AI_CORE ? "an AI core drives it" : "no driver",
                        p.getGameProfile().getName());
                p.displayClientMessage(Component.translatable(verdict == CrewDriveRules.AI_CORE ? "crew.radaraddon.drive_ai_core" : "crew.radaraddon.drive_no_driver"), true);
            }
            return;
        }
        s.forward = fwd;
        var axis = VsPhysics.directionToWorld(c.ship(), new net.minecraft.world.phys.Vec3(fwd.getStepX(), 0, fwd.getStepZ()), false);
        double speed = axis == null ? Double.NaN : VsPhysics.linearVelocity(c.ship()).dot(axis);
        s.intent = s.lease.input(s.intent, p.zza, p.xxa, jumping(p), speed);
        boolean ok = b.drive(c.level(), c.ship(), fwd, s.intent, now);
        if (ok && !s.driving) CrewSeats.log("drive ship %d: driving (forward %s)", shipId, fwd);
        s.driving = ok;
    }

    private static void stop(long shipId, Session s, long now, String why) {
        if (s.driving && s.level != null && s.ship != null && s.forward != null) {
            backend.park(s.level, s.ship, s.forward, now);
            CrewSeats.log("drive ship %d: parked (%s)", shipId, why);
        }
        s.driving = false;
        s.intent = CrewDriveIntent.ZERO;
    }

    /** The driver's seat of the vehicle of {@code seat}: its facing (ship frame), or null when the vehicle has none. */
    @Nullable
    static Direction driverFacing(ServerLevel level, BlockPos seat) {
        for (BlockPos p : CrewBoarding.vehicleSeats(level, seat)) {
            BlockState s = level.getBlockState(p);
            if (!(s.getBlock() instanceof CrewSeatBlock b) || b.role()!=CrewSeatAssign.ROLE_DRIVER) continue;
            Entity e=CrewFleet.occupant(level,p);
            if (e instanceof LivingEntity le && le.isAlive() && (e instanceof Player || CrewKinds.isCrew(e))
                    && CrewFleet.qualified(level,p,e)) return s.getValue(CrewSeatBlock.FACING);
        }
        return null;
    }

    /** Somebody alive sits in the driver's seat: one of our crew, a TAOV crew member, or a player. */
    static boolean driverPresent(ServerLevel level, BlockPos seat) {
        for (BlockPos p : CrewBoarding.vehicleSeats(level, seat)) {
            BlockState s = level.getBlockState(p);
            if (!(s.getBlock() instanceof CrewSeatBlock b) || b.role() != CrewSeatAssign.ROLE_DRIVER) continue;
            CrewSeatEntity se = CrewSeats.seatEntityAt(level, p);
            if (se == null) continue;
            for (Entity e : se.getPassengers()) {
                if (e instanceof LivingEntity le && le.isAlive() && (e instanceof Player || CrewKinds.isCrew(e))
                        && CrewFleet.qualified(level,p,e)) return true;
            }
        }
        return false;
    }

    private static Field jumpingField;
    private static boolean jumpingBroken;

    /** The rider's "jump" key (LivingEntity.jumping, set by the vanilla rider-input packet; SRG f_20899_). */
    static boolean jumping(LivingEntity e) {
        if (jumpingBroken) return false;
        try {
            if (jumpingField == null) jumpingField = ObfuscationReflectionHelper.findField(LivingEntity.class, "f_20899_");
            return jumpingField.getBoolean(e);
        } catch (ReflectiveOperationException | RuntimeException ex) {
            jumpingBroken = true;
            com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("[CREW] cannot read the rider's jump key; space will not brake", ex);
            return false;
        }
    }

    /** The ship was deleted / pooled: its session goes (nothing left to park). */
    public static void shipGone(long shipId) {
        SESSIONS.remove(shipId);
    }

    public static void clear() {
        SESSIONS.clear();
        SEATED_SINCE.clear();
    }

    /** For tests / the debug log: the current intent of a ship's session, or null. */
    @Nullable
    public static CrewDriveIntent intent(long shipId) {
        Session s = SESSIONS.get(shipId);
        return s == null ? null : s.intent;
    }
}
