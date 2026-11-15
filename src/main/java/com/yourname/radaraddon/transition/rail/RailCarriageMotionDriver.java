package com.yourname.radaraddon.transition.rail;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.transition.CarriageToShip;
import com.yourname.radaraddon.transition.TransitionOutcome;
import com.yourname.radaraddon.world.LoadedBlocks;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * CVBG-RAIL-1 step ③ (§3.3 / §3.8 / §3.12): the world side of one server tick of a carriage on its rail - re-scan and
 * derail every {@link #RESCAN_TICKS} (staggered by entity id), the drive blocks with a shaft, the pushes, other
 * carriages (one line: one-dimensional collision resolved by the smaller id; others: their cells are solid), then
 * {@link CarriageMotion#tick}, then an automatic release at an open end or on derail under {@link ReleaseRetry}. Reads
 * loaded chunks only. Server main thread; top-level class.
 */
public final class RailCarriageMotionDriver {

	public static final int RESCAN_TICKS = 20;
	/** Push reach beyond an end face (blocks); a player must face the carriage within this dot product. */
	public static final double PUSH_REACH = 0.35, PUSH_FACING = 0.7;
	static final double SOUND_IMPACT = 0.5;
	static final int SOUND_GAP_TICKS = 10;

	private enum Scan { OK, UNKNOWN, DERAILED }

	private RailCarriageMotionDriver() {}

	/** One tick. False: the carriage turned back into a ship (it is gone). */
	static boolean tick(RailCarriageEntity c, ServerLevel level, long now) {
		RailCarriageState st = c.state();
		if ((c.tickCount + c.getId()) % RESCAN_TICKS == 0) {
			Scan s = rescan(c, level, st);
			if (s == Scan.UNKNOWN) {
				return hold(c, now);                  // the anchor's cell is not loaded: keep the old path, stand still (M3)
			}
			if (s == Scan.DERAILED) {
				return autoRelease(c, level, now, CarriageToShip.Cause.DERAIL);
			}
			c.clearDerailHold();                      // the rail is back (gate-3 review low)
		}
		if (c.derailHeld()) {
			return hold(c, now);                      // a refused derail release: frozen until a click
		}
		RailPath path = st.path;

		// the drive nodes read now (gate-3 round 3 M3): a node or its shaft side not loaded is UNKNOWN, and a carriage at
		// rest does not start then; only a drive block with a shaft drives (design check M4)
		final RailPath dp = path;
		CarriageMotion.DriveRead drive = CarriageMotion.readDrives(path, new CarriageMotion.DriveProbe() {
			@Override
			public CarriageMotion.DriveState state(int node) {
				BlockPos p = RailPathScan.node(dp, node);
				BlockState bs = LoadedBlocks.state(level, p);
				if (bs == null) {
					return CarriageMotion.DriveState.UNKNOWN;
				}
				if (!(bs.getBlock() instanceof SlideRailDriveBlock)) {
					return CarriageMotion.DriveState.NONE;
				}
				if (SlideRailDriveBlock.hasShaft(level, p, bs)) {
					return CarriageMotion.DriveState.SHAFT;
				}
				return SlideRailDriveBlock.shaftSidesLoaded(level, p, bs) ? CarriageMotion.DriveState.NONE : CarriageMotion.DriveState.UNKNOWN;
			}

			@Override
			public float rpm(int node) {
				BlockPos p = RailPathScan.node(dp, node);
				BlockState bs = LoadedBlocks.state(level, p);
				return bs == null ? 0.0F : SlideRailDriveBlock.rpm(level, p, bs);
			}
		});
		double push = push(c, level, path, st);

		List<RailCarriageEntity> sameLine = new ArrayList<>();
		List<RailCarriageEntity> offLine = new ArrayList<>();
		for (RailCarriageEntity o : level.getEntitiesOfClass(RailCarriageEntity.class, c.getBoundingBox().inflate(8.0),
				o -> o != c && !o.released() && o.railContraption() != null)) {
			(onLine(path, o) ? sameLine : offLine).add(o);
		}
		double[] ex = c.extents();
		CarriageMotion.Body self = new CarriageMotion.Body(c.getId(), st.u, st.v, st.mass, ex[0], ex[1]);
		List<CarriageMotion.Body> bodies = new ArrayList<>();
		for (RailCarriageEntity o : sameLine) {
			double[] oe = o.extents();
			bodies.add(new CarriageMotion.Body(o.getId(), o.state().u, o.state().v, o.state().mass, oe[0], oe[1]));
		}
		// other carriages' cells as solid blocks, built only if the sweep asks (gate-3 review M2)
		Set<Long>[] occupied = new Set[1];
		CarriageMotion.World world = (x, y, z) -> {
			if (!offLine.isEmpty()) {
				if (occupied[0] == null) {
					occupied[0] = new HashSet<>();
					for (RailCarriageEntity o : offLine) {
						occupy(o, occupied[0]);
					}
				}
				if (occupied[0].contains(BlockPos.asLong(x, y, z))) {
					return true;
				}
			}
			BlockPos pos = new BlockPos(x, y, z);
			BlockState b = LoadedBlocks.state(level, pos);
			return b == null || !b.getCollisionShape(level, pos).isEmpty();
		};
		CarriageMotion.Result r = CarriageMotion.lineTick(path, st.k, c.leads(), self, bodies, drive, push, world);
		for (int i = 0; i < bodies.size(); i++) {
			if (bodies.get(i).hit) {
				RailCarriageEntity o = sameLine.get(i);
				o.setMotion(o.state().u, bodies.get(i).v, now);   // the smaller id settled the meeting for both
			}
		}
		double u1 = r.u(), v1 = r.v(), impact = r.impact();
		CarriageMotion.Event ev = r.event();

		if (ev == CarriageMotion.Event.RELEASE) {
			if (!c.retry().mayAutoTry(now)) {
				// no automatic try allowed now: hold at the margin, no re-scan, sync only on change (gate-3 review low)
				CarriageMotion.Result h = CarriageMotion.holdAtEnd(path, r);
				boolean moved = h.u() != st.u || h.v() != st.v;
				st.u = h.u();
				st.v = h.v();
				if (moved) {
					c.publishMotion(now);
				}
				return true;
			}
			// the path may be up to RESCAN_TICKS old: look again before turning back into a ship (design check low)
			Scan s = rescan(c, level, st);
			if (s == Scan.UNKNOWN) {
				return hold(c, now);                  // cannot tell what lies past the end: stand still
			}
			if (s == Scan.OK && st.path != path) {
				path = st.path;
				RailPath.End end = path.endAt(u1);
				if (end != RailPath.End.RELEASE) {
					st.u = end == RailPath.End.STOP ? path.clampToStops(u1) : u1;
					st.v = end == RailPath.End.STOP ? CarriageDynamics.impact(v1) : v1;
					c.publishMotion(now);
					return true;
				}
			}
			st.u = u1;
			st.v = v1;
			c.applyPose(now);
			return autoRelease(c, level, now, CarriageToShip.Cause.RAIL_END);
		}
		if (ev != CarriageMotion.Event.NONE && impact > SOUND_IMPACT && now - c.lastSoundTick() >= SOUND_GAP_TICKS) {
			c.markSound(now);
			level.playSound(null, c.getX(), c.getY(), c.getZ(), SoundEvents.ANVIL_LAND, SoundSource.BLOCKS,
					(float) Math.min(1.0, impact / 6.0), 0.8F);
		}
		boolean changed = u1 != st.u || v1 != st.v;
		st.u = u1;
		st.v = v1;
		if (changed) {
			c.publishMotion(now);
		}
		return true;
	}

	/**
	 * Re-scan from the anchor's node (same column, one up, one down: a rail re-laid a block higher or lower only changes
	 * the height). UNKNOWN when any of those cells is not loaded - never a derail (TK-016 4, design check M3).
	 */
	private static Scan rescan(RailCarriageEntity c, ServerLevel level, RailCarriageState st) {
		RailPath path = st.path;
		BlockPos node = RailPathScan.node(path, path.nodeAt(st.u));
		for (int dy : new int[] {0, 1, -1}) {
			BlockPos p = node.above(dy);
			BlockState bs = LoadedBlocks.state(level, p);
			if (bs == null) {
				return Scan.UNKNOWN;
			}
			if (bs.getBlock() instanceof SlideRailBlock && (bs.getValue(SlideRailBlock.AXIS) == Direction.Axis.X) == (path.axis == 0)) {
				RailPath fresh = RailPathScan.scan(level, p);
				if (fresh == null || fresh.axis != path.axis || fresh.lateral != path.lateral) {
					return Scan.DERAILED;
				}
				if (!fresh.equals(path)) {
					st.path = fresh;
					c.publish();
				}
				return Scan.OK;
			}
		}
		return Scan.DERAILED;
	}

	/** Stand still this tick. Always true (the carriage stays). */
	private static boolean hold(RailCarriageEntity c, long now) {
		if (c.state().v != 0.0) {
			c.state().v = 0.0;
			c.publishMotion(now);
		}
		return true;
	}

	/**
	 * Automatic release (open end, derail) under {@link ReleaseRetry}: refused → retry after the cooldown, rolled back
	 * → only a click may try again; meanwhile the carriage holds at the end's margin (one WARN per cause). False:
	 * released.
	 */
	static boolean autoRelease(RailCarriageEntity c, ServerLevel level, long now, CarriageToShip.Cause cause) {
		if (!c.retry().mayAutoTry(now)) {
			if (cause == CarriageToShip.Cause.DERAIL) {
				c.holdDerail();
			}
			return hold(c, now);
		}
		TransitionOutcome o;
		try {
			o = CarriageToShip.release(c, cause, null);
		} catch (RuntimeException e) {
			// outside the transaction's own handling (a pre-check threw): never a ticking-entity crash; click only
			RadarAddonMod.LOGGER.error("[CVBG] rail carriage {}: {} release threw; holding, only a click tries again", c.getId(), cause, e);
			o = TransitionOutcome.refused(com.yourname.radaraddon.transition.ShipEligibility.Reason.CHECK_FAILED);
			c.retry().failed(now, TransitionOutcome.Status.ROLLBACK_FAILED);
			c.state().v = 0.0;
			if (cause == CarriageToShip.Cause.DERAIL) {
				c.holdDerail();
			}
			c.publishMotion(now);
			return true;
		}
		if (o.isOk()) {
			return false;
		}
		c.retry().failed(now, o.status);
		RailCarriageState st = c.state();
		RailPath path = st.path;
		if (path != null) {
			st.u = Math.max(path.uMin() - RailPath.END_MARGIN, Math.min(path.uMax() + RailPath.END_MARGIN, st.u));
		}
		st.v = 0.0;
		if (cause == CarriageToShip.Cause.DERAIL) {
			c.holdDerail();
		}
		c.warnHeld(cause, o);
		c.publishMotion(now);
		return true;
	}

	/** Same line (design check M2): same axis and lateral, and the other's anchor stands on one of this path's rails. */
	static boolean onLine(RailPath path, RailCarriageEntity o) {
		RailCarriageState os = o.state();
		if (o.broken() || os.path == null || os.mode != RailCarriageState.ON_RAIL || os.path.axis != path.axis
				|| os.path.lateral != path.lateral) {
			return false;
		}
		BlockPos n = RailPathScan.node(os.path, os.path.nodeAt(os.u));
		return path.isRailBlock(n.getX(), n.getY(), n.getZ());
	}

	/** Cells of another carriage at its current pose, as world blocks. */
	static void occupy(RailCarriageEntity o, Set<Long> out) {
		double[] e = {o.getX(), o.getY(), o.getZ()};
		double[] q = o.rotation();
		for (int[] l : o.cells()) {
			double[] w = RailPose.carriageWorld(e, q, l[0], l[1], l[2]);
			out.add(BlockPos.asLong((int) Math.floor(w[0]), (int) Math.floor(w[1]), (int) Math.floor(w[2])));
		}
	}

	/**
	 * Summed pushes along +u (§3.12): living entities (not riding anything, not spectators, feet below the anchor's
	 * bottom + 0.5) touching an end face within {@link #PUSH_REACH}, overlapping it across and in height, and heading
	 * toward it - a player by horizontal look (dot &gt; {@link #PUSH_FACING}, not sneaking: the server has no key input
	 * and a player pressed against the face does not move), others by horizontal speed &gt; 0.01. Each entity once.
	 */
	static double push(RailCarriageEntity c, ServerLevel level, RailPath path, RailCarriageState st) {
		double[] ex = c.extents();
		double alongMin = st.u + ex[0], alongMax = st.u + ex[1];
		double acrossCentre = path.lateral + 0.5;
		double bottom = c.getY();
		double total = 0.0;
		for (LivingEntity le : level.getEntitiesOfClass(LivingEntity.class, c.getBoundingBox().inflate(1.0),
				le -> le.isAlive() && !le.isSpectator() && !le.isPassenger())) {
			if (le.getY() > bottom + 0.5 || le.getY() + le.getBbHeight() < bottom + 0.5 + ex[4]) {
				continue;
			}
			double along = path.axis == 0 ? le.getX() : le.getZ();
			double across = path.axis == 0 ? le.getZ() : le.getX();
			double half = le.getBbWidth() / 2.0;
			if (across + half < acrossCentre + ex[2] || across - half > acrossCentre + ex[3]) {
				continue;
			}
			int dir;
			if (along + half >= alongMin - PUSH_REACH && along + half <= alongMin + 0.1) {
				dir = 1;                              // at the -u face, pushing toward +u
			} else if (along - half <= alongMax + PUSH_REACH && along - half >= alongMax - 0.1) {
				dir = -1;
			} else {
				continue;
			}
			if (le instanceof ServerPlayer sp) {
				if (sp.isShiftKeyDown()) {
					continue;
				}
				Vec3 look = sp.getLookAngle();
				double h = Math.sqrt(look.x * look.x + look.z * look.z);
				double toward = h < 1.0e-6 ? 0.0 : (path.axis == 0 ? look.x : look.z) * dir / h;
				if (toward <= PUSH_FACING) {
					continue;
				}
			} else {
				Vec3 m = le.getDeltaMovement();
				if ((path.axis == 0 ? m.x : m.z) * dir <= 0.01) {
					continue;
				}
			}
			total += dir * CarriageDynamics.pushForce(le.getBbWidth());
		}
		return total;
	}

	static void warnHold(RailCarriageEntity c, CarriageToShip.Cause cause, TransitionOutcome o) {
		RadarAddonMod.LOGGER.warn("[CVBG] rail carriage {}: {} release did not complete ({}); holding at the end{}", c.getId(), cause, o,
				o.status == TransitionOutcome.Status.REFUSED ? ", next try in " + ReleaseRetry.COOLDOWN + " ticks"
						: "; only a click on its slide rail tries again");
	}
}
