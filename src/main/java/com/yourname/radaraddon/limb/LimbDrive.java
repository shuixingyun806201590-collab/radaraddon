package com.yourname.radaraddon.limb;

import com.simibubi.create.content.contraptions.actors.seat.SeatEntity;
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

	/**
	 * Server thread: keys from {@code p} (LimbDriveLogic bits). Taken only from a player on a Create seat on a ship with
	 * legs, one a tick, sequence numbers going up (TK-007 §5), and only from the walker's driver while the lease holds.
	 */
	public static void receive(ServerPlayer p, int keys, int seq) {
		if (p == null || !p.isAlive() || !(p.level() instanceof ServerLevel level) || !(p.getVehicle() instanceof SeatEntity seat)) {
			return;
		}
		BlockPos at = seat.blockPosition();
		Object ship = VsPhysics.shipAt(level, at);
		if (ship == null) {
			return;
		}
		long id = VsPhysics.shipId(ship), now = level.getGameTime();
		LimbDriver d = BY_SHIP.get(id);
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
			if (LimbWalk.legs(level, at).isEmpty()) {
				if (NO_LEGS.size() > 256) {
					NO_LEGS.values().removeIf(u -> u <= now);
				}
				NO_LEGS.put(id, now + NO_LEGS_TICKS);   // a seat on a ship without legs (its held keys come every 8 ticks)
				return;
			}
			d = new LimbDriver(p.getUUID(), level.dimension(), id, at.immutable());
			BY_SHIP.put(id, d);
		}
		if (d.lastTick == now || d.seq != Integer.MIN_VALUE && seq - d.seq <= 0) {
			return;   // one a tick; older or repeated
		}
		d.seq = seq;
		d.lastTick = now;
		d.keys = keys & LimbDriveLogic.ALL;
		d.seat = at.immutable();
		d.look = lookOnShip(level, ship, p);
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
			ServerLevel level = server.getLevel(d.dim);
			if (level == null) {
				it.remove();
				continue;
			}
			long now = level.getGameTime();
			List<LimbBaseBlockEntity> legs = LimbWalk.legs(level, d.seat);
			if (legs.isEmpty()) {
				it.remove();
				continue;
			}
			ServerPlayer p = server.getPlayerList().getPlayer(d.driver);
			boolean seated = p != null && p.getVehicle() instanceof SeatEntity s && VsPhysics.shipId(VsPhysics.shipAt(level, s.blockPosition())) == d.ship;
			boolean fresh = seated && LimbDriveLogic.fresh(now, d.lastTick);
			int keys = fresh ? d.keys : 0;
			int state = walkerState(legs);
			double[] out = new double[1];
			int a = LimbDriveLogic.decide(d.state, keys, state, legs.get(0).throttleNow(now), out);
			if (a != LimbDriveLogic.NONE) {
				act(level, d, legs, a, out[0], seated ? p : null);
			}
			if (!fresh && (state == LimbDriveLogic.STANDING || state == LimbDriveLogic.LYING)) {
				it.remove();   // let go and settled: the next driver starts afresh
			}
		}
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

	private static void act(ServerLevel level, LimbDriver d, List<LimbBaseBlockEntity> legs, int a, double v, ServerPlayer p) {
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
				key = v >= LimbDriveLogic.FAST ? "walk_fast" : "walk";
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
				return;
			}
		}
		if (p == null) {
			return;
		}
		// a walk or turn on the spot the legs refused: their reason (LimbWalk's own words) instead of the action
		boolean refused = (a == LimbDriveLogic.WALK || a == LimbDriveLogic.SPIN) && !legs.get(0).walking();
		if (refused) {
			p.displayClientMessage(Component.translatable("message.radaraddon.limb_drive.refused", said), true);
		} else if (key != null) {
			p.displayClientMessage(key.startsWith("walk") ? Component.translatable("message.radaraddon.limb_drive." + key, String.format(java.util.Locale.ROOT, "%.1f", v))
					: Component.translatable("message.radaraddon.limb_drive." + key), true);
		}
	}
}
