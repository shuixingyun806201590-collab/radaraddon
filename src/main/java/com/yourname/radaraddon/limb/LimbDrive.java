package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.crew.CrewSeatEntity;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * LIMB-5 (user 11-18 「那现在能否让驾驶员去操作了」): driving a walker from a Create seat on its ship. The seated player's keys
 * come in by LimbDrivePacket ({@link #receive}); every server tick ({@link #tick}, LimbDriveEvents) each walker with a
 * driver takes one action from LimbDriveLogic through LimbWalk - the same calls as /radar_limb - and the driver is told
 * on the action bar. A walker has one driver at a time (another seat's keys are ignored until the first lets go for
 * {@link LimbDriveLogic#LEASE_TICKS}); keys not resent within that lease, or a driver off the seat, count as let go: the
 * throttle runs down and the walker stands. Server thread only. Top-level class.
 */
public final class LimbDrive {
	/** The walkers with a driver, by ship id. */
	private static final Map<Long, LimbDriver> BY_SHIP = new HashMap<>();
	/** Ships found without legs, by id: the game time until which their seats' keys are dropped unlooked (a boat's seat). */
	private static final Map<Long, Long> NO_LEGS = new HashMap<>();
	/** Ticks a ship found without legs is not looked through again. */
	static final int NO_LEGS_TICKS = 40;
	/** Packets taken from a driver in one tick (more: dropped). */
	static final int PER_TICK = 4;
	/** Ticks without a packet after which a driver's walker is let go whatever it does (it stops itself: a driven walk without one). */
	static final int ORPHAN_TICKS = 400;
	/** Ticks no action is tried after the legs refused one. */
	static final int REFUSED_TICKS = 20;

	private LimbDrive() {}

	/** Server stopping / a new world: no drivers. */
	public static void clear() {
		BY_SHIP.clear();
		NO_LEGS.clear();
	}

	/** Test hook: the driver of the walker on ship {@code ship}, or null. */
	public static LimbDriver driverOf(long ship) {
		return BY_SHIP.get(ship);
	}

	/** Whether the walker on ship {@code ship} has a driver (LimbBaseBlockEntity: a driven walk without one stops). */
	public static boolean drives(long ship) {
		return BY_SHIP.containsKey(ship);
	}

	/**
	 * Server thread: keys from {@code p} (LimbDriveLogic bits). Taken only from a living, non-spectating player on a Create
	 * seat on a ship with legs, in order (sequence numbers going up, TK-007 §5) - the newest of a tick wins, at most
	 * {@link #PER_TICK} a tick (a press and its release can come in one tick; the action is still one a tick, #tick) - and
	 * only from the walker's driver while the lease holds.
	 */
	public static void receive(ServerPlayer p, int keys, int seq) {
		if (p == null || !p.isAlive() || p.isSpectator() || !(p.level() instanceof ServerLevel level)) {
			return;
		}
		BlockPos at = LimbSeat.authorized(p);
		if (at == null) return;
		Object ship = VsPhysics.shipAt(level, at);
		if (ship == null) {
			return;
		}
		long id = VsPhysics.shipId(ship), now = level.getGameTime();
		if (id < 0L) {
			return;   // no id read (VS2ReflectionHelper#getShipId failed): never key unrelated ships together
		}
		LimbDriver d = BY_SHIP.get(id);
		if ((keys&128)!=0) {
			for (var base:LimbTentacleOps.tentacles(level,at)) {
				if(!base.controlledBy(p)) continue;
                var arm=base.tentacleControl();
				if (arm!=null && arm.suspensionInput(p,keys,seq,now)) {
					if (d!=null) { d.keys=0; d.crawling=false; }
					break;
				}
			}
			return;
		}
		if (d != null && !LimbDriveLogic.fresh(now, d.lastTick)) {
			if (d.driver.equals(p.getUUID())) {
				d.seq = Integer.MIN_VALUE;   // the lease ran out: the same driver's numbers start afresh (their client restarted)
			} else {
				d = null;   // another seat takes it
			}
		} else if (d != null && !d.driver.equals(p.getUUID())) {
			return;   // someone else drives it
		}
		if (d == null) {
			Long until = NO_LEGS.get(id);
			if (until != null && now < until) {
				return;   // looked through lately: no legs
			}
			if (LimbWalk.legs(level, at).isEmpty() && (!(p.getVehicle() instanceof CrewSeatEntity)
					|| LimbTentacleOps.tentacles(level,at).size() <= LimbCrawlPlan.MIN_GRIPS)) {
				if (NO_LEGS.size() > 256) {
					NO_LEGS.values().removeIf(u -> u <= now);
				}
				NO_LEGS.put(id, now + NO_LEGS_TICKS);   // a seat on a ship without legs (its held keys come every 8 ticks)
				return;
			}
			d = new LimbDriver(p.getUUID(), level.dimension(), id, at.immutable());
			BY_SHIP.put(id, d);
		}
		if (d.seq != Integer.MIN_VALUE && seq - d.seq <= 0) {
			return;   // older or repeated
		}
		if (d.lastTick == now && ++d.inTick > PER_TICK) {
			return;   // a flood
		}
		if (d.lastTick != now) {
			d.inTick = 1;
		}
		d.seq = seq;
		d.lastTick = now;
		d.mouse = (keys & 64) != 0 && p.getVehicle() instanceof CrewSeatEntity;
		d.keys = keys & LimbDriveLogic.ALL;
		d.seat = at.immutable();
		d.look = p.getVehicle() instanceof CrewSeatEntity seat ? Vec3.atLowerCornerOf(seat.seatFacing().getNormal()) : lookOnShip(level, ship, p);
	}

	/** Where {@code p} looks in the ship's frame, horizontal (TK-004: a seated player may be in the shipyard or in the world). */
	private static Vec3 lookOnShip(ServerLevel level, Object ship, ServerPlayer p) {
		Vec3 look = p.getLookAngle();
		boolean inShipyard = VsPhysics.shipAt(level, p.blockPosition()) != null;
		Vec3 local = inShipyard ? look : VsPhysics.directionToLocal(ship, look, false);
		if (local == null) {
			return null;
		}
		Vec3 flat = new Vec3(local.x, 0.0, local.z);
		return flat.lengthSqr() > 1.0e-6 ? flat.normalize() : null;
	}

	/** Every server tick: each walker with a driver takes this tick's action. */
	public static void tick(MinecraftServer server) {
		if (BY_SHIP.isEmpty()) {
			return;
		}
		Iterator<LimbDriver> it = BY_SHIP.values().iterator();
		while (it.hasNext()) {
			LimbDriver d = it.next();
			try {
				if (!tick(server, d)) {
					it.remove();
				}
			} catch (RuntimeException e) {
				// this walker's actions failed: let it go (a driven walk without a driver stops itself), the rest drive on
				RadarAddonMod.LOGGER.error("[limb_drive] driver of ship {} dropped", d.ship, e);
				it.remove();
			}
		}
	}

	/** One walker's tick: false when its driver is let go (the walker gone, or let go and settled / let go long ago). */
	private static boolean tick(MinecraftServer server, LimbDriver d) {
		ServerLevel level = server.getLevel(d.dim);
		if (level == null) {
			return false;
		}
		long now = level.getGameTime();
		List<LimbBaseBlockEntity> legs = LimbWalk.legs(level, d.seat);
		ServerPlayer p = server.getPlayerList().getPlayer(d.driver);
		boolean seated = p != null && p.level().dimension() == d.dim && d.seat.equals(LimbSeat.authorized(p))
				&& VsPhysics.shipId(VsPhysics.shipAt(level, d.seat)) == d.ship;
		boolean fresh = seated && LimbDriveLogic.fresh(now, d.lastTick)
                && (!(p.getVehicle() instanceof CrewSeatEntity) || now-d.lastTick<9);
		int keys = fresh ? d.keys : 0;
		if (legs.isEmpty()) {
			int forward = ((keys & LimbDriveLogic.W)!=0 ? 1:0) - ((keys & LimbDriveLogic.S)!=0 ? 1:0);
			int right = ((keys & LimbDriveLogic.D)!=0 ? 1:0) - ((keys & LimbDriveLogic.A)!=0 ? 1:0);
			if ((forward|right)==0 || !(p.getVehicle() instanceof CrewSeatEntity)) {
				if (d.crawling) LimbCrawl.hold(d.ship);
				d.crawling=false;
				return fresh;
			}
			if (!d.crawling || now%4==0) {
				Object hull = VsPhysics.shipAt(level,d.seat);
				Vec3 f = d.mouse ? Vec3.directionFromRotation(0,p.getYRot()) : VsPhysics.directionToWorld(hull,d.look,false);
				if (f == null) return false;
				Vec3 dir = new Vec3(f.x*forward-f.z*right,0,f.z*forward+f.x*right).normalize();
				d.crawling = LimbCrawl.steer(level,d.seat,hull,d.ship,dir);
				if (!d.crawling) return false;
			}
			return true;
		}
		if (d.crawling) { LimbCrawl.stop(level,d.seat); d.crawling=false; }
		if (fresh && keys != 0) LimbCoreWalkers.auto(level, d.ship, legs);
		if (LimbCoreWalkers.enabled(d.ship)) {
			// LIMB-7b: on the new core the keys are its command (LimbCoreWalkers#drive), not LimbWalk's actions
			return LimbCoreWalkers.drive(level, d, keys, fresh, seated ? p : null) || now - d.lastTick <= ORPHAN_TICKS && fresh;
		}
		int state = walkerState(legs);
		if (state == LimbDriveLogic.WALKING && legs.get(0).gaitSpeed() > 0.0) {
			d.state.gearSpeed = legs.get(0).gaitSpeed();   // R1: the turn's limit by the walk's real speed (a driver taking over a fast walk too)
			if (!Double.isFinite(d.state.turnSent)) {
				// R1 review (11-18): a driver taking over eases the turn from the legs' own rate, not in a tick from nothing
				double r = legs.get(0).turnRate();
				d.state.turnSent = Double.isFinite(r) ? r : 0.0;
			}
		}
		if (now >= d.holdUntil) {
			double[] out = new double[1];
			int a = LimbDriveLogic.decide(d.state, keys, state, legs.get(0).throttleNow(now), out);
			if (a != LimbDriveLogic.NONE && !act(level, d, legs, a, out[0], seated ? p : null)) {
				d.holdUntil = now + REFUSED_TICKS;   // the legs refused it: not again every tick
			}
		}
		// let go and settled: the next driver starts afresh; let go long ago and never settled: dropped (a driven walk stops itself)
		return fresh || state != LimbDriveLogic.STANDING && state != LimbDriveLogic.LYING && now - d.lastTick <= ORPHAN_TICKS;
	}

	/** The walker now, for LimbDriveLogic: busy while jumping, lying down by height or slowing to a stop (public: the real-game test reads it). */
	public static int walkerState(List<LimbBaseBlockEntity> legs) {
		boolean busy = false, spin = false, walk = false, off = false, standing = true;
		for (LimbBaseBlockEntity b : legs) {
			int g = b.gait();
			busy |= b.jumping() || b.lyingDown() || (g == LimbGait.TROT || g == LimbGait.CRAWL) && b.gaitStop() >= 0L;
			spin |= b.spinning();
			walk |= b.walking();
			off |= g == LimbGait.OFF;
			standing &= g == LimbGait.STAND && b.feet();
		}
		if (busy) {
			return LimbDriveLogic.BUSY;
		}
		if (spin) {
			return LimbDriveLogic.SPINNING;
		}
		if (walk) {
			return LimbDriveLogic.WALKING;
		}
		if (standing) {
			return LimbDriveLogic.STANDING;
		}
		return off ? LimbDriveLogic.LYING : LimbDriveLogic.BUSY;
	}

	/** The leg whose base faces nearest where the driver looks (the walk's front); the first leg when not known. */
	static BlockPos front(List<LimbBaseBlockEntity> legs, Vec3 look) {
		LimbBaseBlockEntity best = legs.get(0);
		if (look == null) {
			return best.getBlockPos();
		}
		double most = Double.NEGATIVE_INFINITY;
		for (LimbBaseBlockEntity b : legs) {
			Direction f = b.facing();
			double dot = f.getStepX() * look.x + f.getStepZ() * look.z;
			if (dot > most + 1.0e-9) {
				most = dot;
				best = b;
			}
		}
		return best.getBlockPos();
	}

	/**
	 * Does action {@code a} through LimbWalk (as /radar_limb) and tells the driver; false when the legs refused it (a stand,
	 * walk, turn on the spot, jump or lying down that did not begin - their reason shown instead). A walk or turn on the spot
	 * begun is marked driven (LimbBaseBlockEntity#driven: without a driver later it stops itself).
	 */
	private static boolean act(ServerLevel level, LimbDriver d, List<LimbBaseBlockEntity> legs, int a, double v, ServerPlayer p) {
		// every call as /radar_limb at a base: the one facing where the driver looks (the stand's and the walk's frame)
		BlockPos base = front(legs, d.look);
		String said;
		String key;
		switch (a) {
			case LimbDriveLogic.STAND -> {
				said = LimbWalk.stand(level, base);
				key = "stand";
			}
			case LimbDriveLogic.WALK -> {
				said = LimbWalk.walk(level, base, v, LimbGait.TROT);
				key = v >= LimbDriveLogic.TOP ? "walk_fast" : "walk";
			}
			case LimbDriveLogic.THROTTLE -> {
				said = LimbWalk.throttle(level, base, v);
				key = null;
			}
			case LimbDriveLogic.TURN -> {
				said = LimbWalk.turn(level, base, v);
				key = null;
			}
			case LimbDriveLogic.SPIN -> {
				said = LimbWalk.turn(level, base, v);
				key = v > 0.0 ? "spin_right" : "spin_left";
			}
			case LimbDriveLogic.SPIN_STOP -> {
				said = LimbWalk.turn(level, base, 0.0);
				key = "spin_stop";
			}
			case LimbDriveLogic.STOP -> {
				said = LimbWalk.stop(level, base);
				key = "stop";
			}
			case LimbDriveLogic.JUMP_UP -> {
				said = LimbWalk.jump(level, base, LimbPose.JUMP_DEFAULT);
				key = "jump";
			}
			case LimbDriveLogic.LIE -> {
				said = LimbWalk.relax(level, base);
				key = "lie";
			}
			default -> {
				return true;
			}
		}
		LimbBaseBlockEntity first = legs.get(0);
		boolean begun = switch (a) {
			case LimbDriveLogic.STAND -> first.gait() != LimbGait.OFF;
			case LimbDriveLogic.WALK, LimbDriveLogic.SPIN -> first.walking();
			case LimbDriveLogic.JUMP_UP -> first.jumping();
			case LimbDriveLogic.LIE -> first.lyingDown() || first.gait() == LimbGait.OFF;
			default -> true;
		};
		if (begun && (a == LimbDriveLogic.WALK || a == LimbDriveLogic.SPIN)) {
			long now = level.getGameTime();
			for (LimbBaseBlockEntity b : legs) {
				b.driven(now);
			}
		}
		if (p != null) {
			// refused: the legs' reason (LimbWalk's own words) instead of the action
			if (!begun) {
				p.displayClientMessage(Component.translatable("message.radaraddon.limb_drive.refused", said), true);
			} else if (key != null) {
				p.displayClientMessage(key.startsWith("walk") ? Component.translatable("message.radaraddon.limb_drive." + key, String.format(java.util.Locale.ROOT, "%.1f", v))
						: Component.translatable("message.radaraddon.limb_drive." + key), true);
			}
		}
		return begun;
	}
}
