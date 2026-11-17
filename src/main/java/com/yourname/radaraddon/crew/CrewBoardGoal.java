package com.yourname.radaraddon.crew;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;

/**
 * CREW-P1 card 3.2-4: walk to the vehicle side, climb, sit. Works for any PathfinderMob with a {@link CrewOrder} - ours and, via
 * the TAOV bridge, TAOV crew NPCs. Two stages on purpose: vanilla pathfinding does not walk on VS ship blocks (they live in the
 * shipyard), so the walk ends at a standable point outside the vehicle's world box and the "climb" puts the mob on the seat.
 * All decisions come from {@link CrewBoardState}; this class only reads the world and carries them out. Top-level.
 */
public class CrewBoardGoal extends Goal {
    private final PathfinderMob mob;

    public CrewBoardGoal(PathfinderMob mob) {
        this.mob = mob;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
    }

    @Override
    public boolean canUse() {
        return !mob.level().isClientSide && CrewOrders.has(mob.getUUID()) && !(mob.getVehicle() instanceof CrewSeatEntity);
    }

    @Override
    public boolean canContinueToUse() {
        return canUse();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        if (!(mob.level() instanceof ServerLevel level)) return;
        CrewOrder o = CrewOrders.get(mob.getUUID());
        if (o == null) return;
        long now = level.getGameTime();
        if (!o.dim.equals(level.dimension())) {
            CrewBoarding.end(level, mob, "crew.radaraddon.board_failed");
            return;
        }
        if (o.state == CrewBoardState.WALK && now >= o.nextApproach) {
            o.approach = CrewBoarding.approach(level, o);
            o.approachFound = o.approach != null;
            o.nextApproach = now + 20;
        }
        Vec3 me = CrewSeats.worldPos(mob);
        Vec3 seatW = CrewSeats.blockWorld(level, o.seat);
        double horiz = Double.NaN, height = Double.NaN;
        if (me != null && o.approach != null) {
            double dx = o.approach.x - me.x, dz = o.approach.z - me.z;
            horiz = Math.sqrt(dx * dx + dz * dz);
            height = o.approach.y - me.y;
        }
        double toSeat = me != null && seatW != null ? me.distanceTo(seatW) : Double.NaN;
        CrewSeatEntity se = CrewSeats.seatEntityAt(level, o.seat);
        boolean seatFree = CrewBoarding.seatLoaded(level, o.seat) && (se == null || se.getPassengers().isEmpty());
        // code review 8g: loaded / ownerOnShip are real (they were fixed true / false); an unloaded seat releases the order now
        // instead of waiting for the reservation to run out
        ServerPlayer owner = ownerPlayer(level);
        CrewBoardIn in = new CrewBoardIn(now, o.since, horiz, height, toSeat, CrewBoarding.vehicleSpeed(level, o.seat),
                CrewBoarding.reservationMine(level, o, mob.getUUID()), ownerOk(level), owner != null && CrewFollowGoal.onShip(owner),
                CrewBoarding.seatLoaded(level, o.seat), mob.isAlive(), o.approachFound, seatFree);
        CrewBoardOut out = CrewBoardState.step(o.state, in);
        if (out.restartClock()) o.since = now;
        switch (out.action()) {
            case CrewBoardState.A_MOVE -> {
                if (now >= o.nextPath && o.approach != null) {
                    // accuracy 0: walk onto the approach block itself. moveTo(x, y, z) paths to within 1 block, which can stop
                    // ~1.5 m off an approach point on a block edge - outside ARRIVE_HORIZONTAL, so the crew member stood there
                    // until the walk timeout (container demo 11-17: 2/3 seated after 10 s, the third 1.49-1.52 m away).
                    Path path = mob.getNavigation().createPath(BlockPos.containing(o.approach), 0);
                    if (path != null) mob.getNavigation().moveTo(path, 1.0);
                    o.nextPath = now + 10;
                }
            }
            case CrewBoardState.A_WAIT_STOP -> mob.getNavigation().stop();
            case CrewBoardState.A_SIT -> {
                mob.getNavigation().stop();
                boolean sat = CrewSeats.sit(level, o.seat, mob);
                CrewBoarding.end(level, mob, sat ? null : "crew.radaraddon.board_taken");
                if (mob instanceof CrewMember m) m.setCrewState(CrewBoardState.FOLLOW);
                return;
            }
            case CrewBoardState.A_RELEASE -> CrewBoarding.end(level, mob, null);
            case CrewBoardState.A_GIVE_UP_FAR -> CrewBoarding.end(level, mob, "crew.radaraddon.board_far");
            case CrewBoardState.A_GIVE_UP_NO_SPOT -> CrewBoarding.end(level, mob, "crew.radaraddon.board_no_spot");
            case CrewBoardState.A_GIVE_UP_TAKEN -> CrewBoarding.end(level, mob, "crew.radaraddon.board_taken");
            default -> { }
        }
        if (out.state() == CrewBoardState.CLIMB && o.state == CrewBoardState.WALK) {
            CrewSeats.log("%s at the vehicle side for seat %s: %s", mob.getStringUUID(), o.seat.toShortString(),
                    !o.approachFound ? "boarding directly (no footing beside the vehicle, seat within reach)"
                            : horiz <= CrewRules.ARRIVE_HORIZONTAL ? "walked there" : "boarding directly (walk timed out, seat within reach)");
        }
        if (out.state() == CrewBoardState.CLIMB) mob.getNavigation().stop();
        o.state = out.state() == CrewBoardState.SEATED ? o.state : out.state();
        if (o.approach != null) mob.getLookControl().setLookAt(o.approach.x, o.approach.y + 1, o.approach.z);
    }

    /** Ours: the owner is online, in this dimension and alive. TAOV crew: no owner (TAOV has none) -> always true. */
    private boolean ownerOk(ServerLevel level) {
        if (!(mob instanceof CrewMember m) || m.owner() == null) return true;
        return ownerPlayer(level) != null;
    }

    @org.jetbrains.annotations.Nullable
    private ServerPlayer ownerPlayer(ServerLevel level) {
        if (!(mob instanceof CrewMember m) || m.owner() == null) return null;
        ServerPlayer p = level.getServer().getPlayerList().getPlayer(m.owner());
        return p != null && p.isAlive() && p.level() == level ? p : null;
    }

    @Override
    public void stop() {
        mob.getNavigation().stop();
    }
}
