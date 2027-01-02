package com.yourname.radaraddon.tank;

import com.yourname.radaraddon.ai.ground.GroundNavGoto;
import com.yourname.radaraddon.ai.ground.GroundPilots;
import com.yourname.radaraddon.ai.ground.ifv.GroundIfvTarget;
import com.yourname.radaraddon.ai.ground.ifv.GroundIfvTargets;
import com.yourname.radaraddon.campaign.FriendlyArmor;
import com.yourname.radaraddon.compat.taov.TaovFactionBridge;
import com.yourname.radaraddon.crew.CrewMember;
import com.yourname.radaraddon.crew.CrewSeatEntity;
import com.yourname.radaraddon.crew.CrewSeatTicker;
import com.yourname.radaraddon.turret.TurretLease;
import com.yourname.radaraddon.vehicle.wheel.GroundDriveOverride;
import com.yourname.radaraddon.vehicle.wheel.WheelVec;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import com.yourname.radaraddon.cannon.CannonScopeOccupancy;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.vs2.WorldShipRayHit;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Drives player-built VS tanks when a CrewMember occupies tank_command_seat:
 * - Registers the hull as a friendly AI tank in FriendlyArmor / Tactical Radio RTS (RegionOrders)
 * - Steps GroundPilots for wheel/track locomotion (works with existing tires & tracks untouched)
 * - Acquires hostile targets and aims/fires TurretRing + TankCannon + secondary weapons
 */
@Mod.EventBusSubscriber(modid = "radaraddon")
public final class TankCrewAi {
    private static final double ENGAGE_RANGE = 220.0;
    private static final double FOCUS_RANGE = 260.0;
    private static final double SECONDARY_RANGE = 90.0;
    private static final float AI_TURRET_SLEW = 28.0f;
    private static final double FIRE_ALIGN_COS = Math.cos(Math.toRadians(3.0));

    private static final Map<Long, TankCrewState> ACTIVE = new HashMap<>();

    private TankCrewAi() {}

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        var seats = CrewSeatTicker.snapshot();
        if (seats.isEmpty() && ACTIVE.isEmpty()) return;
        Set<Long> seen = new HashSet<>();
        for (CrewSeatEntity se : seats) {
            if (se.isRemoved() || !(se.level() instanceof ServerLevel sl) || !VsPhysics.isLiveLevel(sl)) continue;
            BlockPos pos = se.seatPos();
            if (pos == null || se.getPassengers().isEmpty()) continue;
            Entity rider = se.getPassengers().get(0);
            if (!(rider instanceof CrewMember crew) || !crew.isAlive() || crew.owner() == null) continue;
            if (!(ExistingBlockEntities.get(sl, pos) instanceof TankSeatBlockEntity seat)
                    || !seat.seatId().equals(se.seatId())) continue;
            Object ship = TankFeed.carrier(sl, pos);
            long sid = VsPhysics.shipId(ship);
            if (ship == null || sid <= 0) continue;
            if (TankSeatSessions.driving(sid)) continue;
            ServerPlayer owner = sl.getServer().getPlayerList().getPlayer(crew.owner());
            if (owner == null || owner.serverLevel() != sl || !owner.isAlive() || owner.isSpectator()
                    || !TankSeatSessions.allowed(owner, sid) || !seen.add(sid)) continue;
            String team = resolveTeam(owner, crew.owner());
            Direction facing = seat.getBlockState().getValue(TankStationBlock.FACING);

            TankCrewState state = ACTIVE.get(sid);
            if (state == null || state.level != sl || !state.token.equals(seat.seatId()) || !state.ownerId.equals(crew.owner())) {
                if (state != null) release(state);
                state = new TankCrewState(sl, sid, pos, facing, seat.seatId(), crew.owner(), team);
                ACTIVE.put(sid, state);
            } else {
                state.seatPos = pos.immutable();
                state.seatFacing = facing;
                state.team = team;
            }
            seat.powered(true);
            step(state, sl, ship, seat, crew, owner, sl.getGameTime());
        }

        if (!ACTIVE.isEmpty()) {
            for (Iterator<Map.Entry<Long, TankCrewState>> it = ACTIVE.entrySet().iterator(); it.hasNext(); ) {
                Map.Entry<Long, TankCrewState> en = it.next();
                if (!seen.contains(en.getKey())) {
                    release(en.getValue());
                    it.remove();
                }
            }
        }
    }

    static void playerTookOver(long id) {
        TankCrewState state = ACTIVE.remove(id);
        if (state != null) release(state);
    }

    private static String resolveTeam(ServerPlayer owner, UUID ownerId) {
        if (owner != null) {
            String key = TaovFactionBridge.teamKey(owner);
            if (key != null && !key.isBlank()) return key;
        }
        return ownerId.toString();
    }

    private static void step(TankCrewState s, ServerLevel sl, Object ship, TankSeatBlockEntity seat,
                             CrewMember crew, ServerPlayer owner, long now) {
        // 1. Run GroundPilots so GroundNavGoto / RTS movement drives the player's wheels or tracks directly
        GroundPilots.coreTick(sl, s.seatPos, s.seatFacing, "");

        // 2. Register & tick in FriendlyArmor + Tactical Radio RTS (RegionOrders / RegionControl)
        boolean mayFire = FriendlyArmor.readyCustom(sl, s.shipId, s.seatPos, s.token, s.ownerId, s.team);

        // 3. Refresh vehicle topology & auto-assemble turret ring if needed
        if (s.rig == null || now >= s.rescanAt || (s.rig.gun == null && s.rig.ring != null && s.rig.ring.active())) {
            boolean first = s.rig == null;
            s.rig = new TankTopology(sl, seat, ship, first);
            s.rescanAt = now + (s.rig.gun == null ? 5 : 20);
            if (s.heldRing != null && s.heldRing != s.rig.ring) {
                releaseRing(s);
            }
        }

        // 4. Combat AI (main gun + turret ring + secondary weapons)
        if (!mayFire || !s.rig.operational()
                || CannonScopeOccupancy.occupant(sl, s.rig.mount.getBlockPos()) != null) {
            s.target = null;
            s.secondary.release();
            releaseRing(s);
            return;
        }

        ITankMainGun gun = s.rig.gun;
        Vec3 origin = gun.pivotWorld();
        if (origin == null || !Double.isFinite(origin.x + origin.y + origin.z)) return;

        // Priority 1: Tactical Radio focus target (attack order on enemy hull)
        long focusHull = FriendlyArmor.orderedShip(sl, s.shipId);
        GroundIfvTarget focused = focusHull > 0 ? GroundIfvTargets.marked(sl, s.shipId, origin, FOCUS_RANGE, focusHull, null) : null;
        if (focused != null && canEngage(sl, s.shipId, origin, focused)) {
            s.target = focused;
        } else {
            // Priority 2: Refresh current target
            if (s.target != null) {
                GroundIfvTarget fresh = GroundIfvTargets.refresh(sl, s.shipId, origin, ENGAGE_RANGE, s.target);
                if (fresh != null && canEngage(sl, s.shipId, origin, fresh)) {
                    s.target = fresh;
                } else {
                    s.target = null;
                }
            }
            // Priority 3: Scan for nearest/highest-priority hostile target
            if (s.target == null && now >= s.nextScan) {
                s.nextScan = now + 15;
                int count = GroundIfvTargets.gatherArmorFirst(sl, s.shipId, origin, ENGAGE_RANGE, s.targetBuf);
                for (int i = 0; i < count; i++) {
                    GroundIfvTarget cand = s.targetBuf[i];
                    if (cand != null && canEngage(sl, s.shipId, origin, cand)) {
                        s.target = cand;
                        break;
                    }
                }
            }
        }

        GroundIfvTarget target = s.target;
        if (target == null) {
            s.secondary.release();
            releaseRing(s);
            return;
        }

        // Select ammo: APFSDS for armored/ship targets, HEFRAG for soft targets when supported
        TankAmmoKind ammo = target.shipId() > 0 || target.armored()
                ? TankAmmoKind.APFSDS
                : (TankAmmoKind.HEFRAG.allowed(gun.caliber()) ? TankAmmoKind.HEFRAG : TankAmmoKind.APFSDS);

        double range = origin.distanceTo(target.position());
        double flightSeconds = range / Math.max(1.0, ammo.speed() * 20.0);
        Vec3 aimPoint = target.position().add(target.velocity().scale(flightSeconds));
        Vec3 desired = aimPoint.subtract(origin);
        if (desired.lengthSqr() < 1e-6) return;
        desired = desired.normalize();

        // Command turret ring yaw & main gun pitch
        Vec3 axis = TankSeatSessions.compensatedBearing(desired, ammo, gun.caliber(), range);
        float yawCmd = TankSeatSessions.ringCommand(VsPhysics.rotation(ship), axis, gun.facing().toYRot());
        if (!s.rig.ring.command(TurretLease.AI, yawCmd, AI_TURRET_SLEW)) {
            s.secondary.release();
            releaseRing(s);
            return;
        }
        s.heldRing = s.rig.ring;
        gun.selectAmmoType(ammo);
        TankSeatSessions.lay(gun, desired, range);

        // Fire main gun when aligned and clear of friendlies
        Vec3 bore = gun.directionWorld();
        Vec3 expected = TankFlight.compensate(ammo, desired, Math.max(0, range - TankGunSpec.of(gun.caliber()).muzzleOffset())).normalize();
        if (bore.dot(expected) >= FIRE_ALIGN_COS
                && !GroundIfvTargets.friendlyInLine(sl, s.shipId, gun.muzzleWorld(), aimPoint, target)) {
            gun.requestFire(crew.getUUID());
        }

        // Fire secondary weapons against infantry/soft targets or close-range threats
        if (owner != null && !s.rig.secondaries.isEmpty() && (target.shipId() <= 0 || range <= SECONDARY_RANGE)) {
            s.secondary.step(s.rig, owner, TankInputPacket.SECONDARY, aimPoint, now);
        } else {
            s.secondary.release();
        }
    }

    private static boolean canEngage(ServerLevel sl, long ownShipId, Vec3 origin, GroundIfvTarget target) {
        Vec3 pos = target.position();
        if (pos == null || !Double.isFinite(pos.x + pos.y + pos.z)) return false;
        if (origin.distanceToSqr(pos) < 16.0) return false;
        if (GroundIfvTargets.friendlyInLine(sl, ownShipId, origin, pos, target)) return false;
        if (!WorldShipRayClip.loadedColumns(sl, origin, pos)) return false;
        return clearLine(WorldShipRayClip.clip(sl, origin, pos, ownShipId), target.shipId());
    }

    static boolean clearLine(WorldShipRayHit hit, long targetShip) {
        return hit != null && (hit.miss() || (targetShip > 0 && hit.shipId() == targetShip));
    }

    private static void releaseRing(TankCrewState s) {
        if (s.heldRing != null && !s.heldRing.isRemoved()) {
            s.heldRing.halt(TurretLease.AI);
        }
        s.heldRing = null;
    }

    private static void release(TankCrewState s) {
        releaseRing(s);
        s.secondary.release();
        FriendlyArmor.releaseCustom(s.level, s.shipId, s.token);
        GroundNavGoto.stop(s.shipId);
        GroundPilots.forget(s.shipId);
        if (!TankSeatSessions.driving(s.shipId)) {
            Object ship = VsPhysics.loadedShipById(s.level, s.shipId);
            if (ship != null) {
                VsPhysics.groundDrive(ship, GroundDriveOverride.park(
                        new WheelVec(s.seatFacing.getStepX(), 0, s.seatFacing.getStepZ()), s.level.getGameTime()));
            }
        }
        if (ExistingBlockEntities.get(s.level, s.seatPos) instanceof TankSeatBlockEntity seat
                && !TankSeatSessions.occupied(s.level, s.seatPos)) {
            seat.powered(false);
        }
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (!(event.getLevel() instanceof ServerLevel sl)) return;
        for (Iterator<Map.Entry<Long, TankCrewState>> it = ACTIVE.entrySet().iterator(); it.hasNext(); ) {
            TankCrewState s = it.next().getValue();
            if (s.level == sl) {
                release(s);
                it.remove();
            }
        }
    }

    @SubscribeEvent
    public static void stopping(ServerStoppingEvent event) {
        for (TankCrewState s : ACTIVE.values()) release(s);
        ACTIVE.clear();
    }
}
