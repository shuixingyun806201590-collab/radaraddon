package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.limb.core.CorePlanner;
import com.yourname.radaraddon.vs2.VsFootInducer;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * Seated walkers with four or more legs use the terrain planner. Manual overrides last until
 * pooling or server stop. Reject an unsupported assembly once, not every driver tick.
 */
public final class LimbCoreWalkers {
	/**
	 * Cruise / top gear (m/s) and the turn on the spot (deg/s), as the old core's driver (LimbDriveLogic); walking, the turn
	 * is its LimbDriveLogic#turnRate for the gear (5 m/s 15 deg/s, 18 m/s 4.2: LAT_MAX).
	 */
	public static final double CRUISE = LimbDriveLogic.CRUISE, TOP = LimbDriveLogic.TOP, TURN_SPIN = LimbDriveLogic.SPIN_RATE;
	/** Below this (m/s) the walker counts as stopped: a new walk takes the driver's look as its direction. */
	public static final double STILL = 0.5;
	/** Ticks a walker getting up is left to rise before the keys walk it (as the old core: up first, then the walk held). */
	public static final long RISE_TICKS = 20;

	private static final Map<Long, LimbCoreWalker> BY_SHIP = new HashMap<>();
	private static final Set<Long> POOLED = ConcurrentHashMap.newKeySet();
	private static boolean listening;
	private static final Set<Long> manualOld = new java.util.HashSet<>();
	private static final Set<Long> failed = new java.util.HashSet<>();

	private static void listen() {
		if (!listening) {
			listening = true;
			VsPhysics.onShipPooled(POOLED::add);
		}
	}

	static void auto(ServerLevel level, long id, List<LimbBaseBlockEntity> legs) {
		if (legs.size() < 4 || id < 0 || BY_SHIP.containsKey(id) || manualOld.contains(id) || failed.contains(id)) return;
		listen();
        var walker=new LimbCoreWalker(id,level.dimension(),legs.get(0).getBlockPos().immutable());
        if (StalkerCore.bound(id)!=null) walker.stalkerForward=LimbKinematics.forward(net.minecraft.core.Direction.WEST.get2DDataValue());
        BY_SHIP.put(id,walker);
	}

	static LimbCoreWalker forStalker(ServerLevel level,long id,BlockPos anchor) {
        if (manualOld.contains(id) || failed.contains(id) || StalkerCore.bound(id)==null) return null;
        listen();
        return BY_SHIP.computeIfAbsent(id,k -> new LimbCoreWalker(k,level.dimension(),anchor));
    }

    private LimbCoreWalkers() {}

	/** Whether ship {@code ship} runs on the new core. */
	public static boolean enabled(long ship) {
		return BY_SHIP.containsKey(ship);
	}

	@Nullable
	public static boolean navigating(long ship) {
		var w = BY_SHIP.get(ship);
		return w != null && w.pilot != null;
	}

	public static LimbCoreWalker walker(long ship) {
		return BY_SHIP.get(ship);
	}

	/** Switches the walker of the base at {@code base} to the new core ({@code on}) or back; what to tell the player. */
	public static Component set(ServerLevel level, BlockPos base, boolean on) {
		Object ship = VsPhysics.shipAt(level, base);
		long id = VsPhysics.shipId(ship);
		if (ship == null || id < 0L || LimbWalk.legs(level, base).isEmpty()) {
			return Component.translatable("message.radaraddon.limb_core.no_walker");
		}
		listen();
		failed.remove(id);
		if (on) {
			manualOld.remove(id);
			BY_SHIP.computeIfAbsent(id, k -> new LimbCoreWalker(k, level.dimension(), base));
			return Component.translatable("message.radaraddon.limb_core.on");
		}
		manualOld.add(id);
		remove(level, id);
		return Component.translatable("message.radaraddon.limb_core.off");
	}

	/** The walker of ship {@code id} back on the old core: the physics drops the new core's targets at once. */
	private static void remove(@Nullable ServerLevel level, long id) {
		LimbCoreWalker w = BY_SHIP.remove(id);
		if (w != null) release(level, w);
	}

	private static void release(@Nullable ServerLevel level, LimbCoreWalker w) {
		w.assist.clear();
		if (level != null) {
			VsFootInducer ind = VsPhysics.footControllerIfPresent(VsPhysics.shipById(level, w.ship));
			if (ind != null) {
				ind.dropCore();
			}
		}
	}

	/** Server stopping / a new world: none. */
	public static void clear() {
		BY_SHIP.clear();
		manualOld.clear();
		failed.clear();
		POOLED.clear();
	}

	/** Every server tick: each walker on the new core plans; a walker without a driver lately stands. */
	public static void tick(MinecraftServer server) {
		for (Long id : POOLED) {
			BY_SHIP.remove(id);
			manualOld.remove(id);
			failed.remove(id);
			POOLED.remove(id);
		}
		Iterator<LimbCoreWalker> it = BY_SHIP.values().iterator();
		while (it.hasNext()) {
			LimbCoreWalker w = it.next();
			ServerLevel level = server.getLevel(w.dim);
			try {
				if (level == null) {
					it.remove();
					continue;
				}
				if (level.getGameTime() - w.cmdTick > LimbDriveLogic.LEASE_TICKS) {
					w.cmd.brake = true;
                    w.cmd.dash = w.cmd.manual = w.cmd.low = false;
					w.cmd.side = 0;
					w.cmd.speed = 0.0;   // nobody drives it: it stops and stands
					w.cmd.turn = 0.0;
				}
				if (!w.tick(level)) {
					if (w.unsupported) failed.add(w.ship);
					release(level, w);
					it.remove();
				}
			} catch (RuntimeException e) {
				// this walker failed: back on the old core (its legs are their own again in two ticks), the rest plan on
				RadarAddonMod.LOGGER.error("[limb_core] walker of ship {} dropped", w.ship, e);
				it.remove();
				failed.add(w.ship);
				release(level, w);
			}
		}
	}

	/**
	 * A seated driver's keys ({@link LimbDriveLogic} bits) on a walker on the new core (LimbDrive#tick): W the cruise, with
	 * sprint at the start the top gear, S brakes (held standing {@link LimbDriveLogic#PARK_TICKS}: lies down), A / D turn (on the spot
	 * when standing), space jumps on the press; lying, W / A / D / space get it up. The walk's direction: the ship's
	 * horizontal axis nearest the driver's look when it sets off (as the old core's driver: LimbDrive#front). True while the
	 * driver holds it (keys fresh), or it still moves.
	 */
	static boolean drive(ServerLevel level, LimbDriver d, int keys, boolean fresh, @Nullable ServerPlayer p) {
		LimbCoreWalker w = BY_SHIP.get(d.ship);
		if (w == null) {
			return false;
		}
		long now = level.getGameTime();
		if (w.stalker != null) w.stalker.stop();
		if (fresh && keys != 0 && w.pilot != null) w.stopPilot();
		if (w.pilot != null) {
			w.cmd.manual=w.cmd.dash=w.cmd.low=false;
			w.cmd.side=0;
			return fresh;
		}
		CorePlanner plan = w.planner();
		boolean brake = fresh && (keys & LimbDriveLogic.S) != 0;
		boolean fwd = !brake && (keys & LimbDriveLogic.W) != 0;
		w.cmd.brake = brake || !fresh;
		w.cmd.side=0;
		w.cmd.low=w.cmd.dash=false;
		boolean crew=p!=null && p.getVehicle() instanceof com.yourname.radaraddon.crew.CrewSeatEntity;
		w.cmd.manual=crew;
		boolean jump = (keys & LimbDriveLogic.JUMP) != 0, sprint = (keys & LimbDriveLogic.SPRINT) != 0;
		int turn = ((keys & LimbDriveLogic.D) != 0 ? 1 : 0) - ((keys & LimbDriveLogic.A) != 0 ? 1 : 0);
		boolean press = jump && !d.state.jumpWas;
		d.state.jumpWas = jump;
		Object ship = VsPhysics.shipAt(level, w.anchor());
		Vec3 v = VsPhysics.linearVelocity(ship);
		double speedNow = Math.hypot(v.x, v.z);
		String said = null;
		if (plan != null && plan.lying()) {
			com.yourname.radaraddon.limb.core.CoreState s = (fwd || turn != 0 || press || crew && brake && (keys&LimbDriveLogic.W)==0) && ship != null ? LimbCoreWalker.state(ship) : null;
			if (s != null) {
				plan.standUp(s, new LimbCoreGround(level, s.p[1]));
				w.riseUntil = now + RISE_TICKS;
				said = "stand";
			}
			w.cmd.speed = 0.0;
			w.cmd.turn = 0.0;
		} else if (now < w.riseUntil) {
			w.cmd.speed = 0.0;   // getting up: the keys walk it once it has risen
			w.cmd.turn = 0.0;
		} else {
			double[] desired=axisNearest(ship,d.look);
			if (desired!=null && (crew || speedNow<STILL && fwd)) w.cmd.dir=desired;
			w.cmd.turn=0;
			if (crew) {
				d.maneuver.update(w.cmd,fresh?keys:0,now,speedNow);
				if (!fresh) {w.cmd.speed=w.cmd.side=0; w.cmd.dash=false;}
				if (fresh && d.mouse && ship!=null && !w.cmd.low && !w.cmd.brake) {
					Vec3 face=VsPhysics.directionToWorld(ship,d.look,false);
					Vec3 look=Vec3.directionFromRotation(0,p.getYRot());
					if (face!=null && Math.hypot(face.x,face.z)>0.25) {
						double yaw=Math.toDegrees(Math.atan2(face.x*look.z-face.z*look.x,face.x*look.x+face.z*look.z));
						LimbManeuver.follow(w.cmd,yaw);
					}
				}
			} else {
				w.cmd.speed=fwd?(sprint?TOP:CRUISE):0;
				w.cmd.turn=turn*(fwd?30:60);
			}
			if (press) {
				w.cmd.jump = true;
				said = "jump";
			}
			if ((crew?w.cmd.low:brake) && speedNow < STILL && turn == 0) {
				if (d.state.parkHeld++ >= LimbDriveLogic.PARK_TICKS) {
					w.cmd.lie = true;
					d.state.parkHeld = 0;
					said = "lie";
				}
			} else {
				d.state.parkHeld = 0;
			}
		}
		if (Boolean.getBoolean("radaraddon.limbTrace") && (d.lastTick==now || now%10==0))
            com.mojang.logging.LogUtils.getLogger().info("[limb-drive] t={} seq={} fresh={} bits={} sprint={} brake={} forward={} side={} turn={} actual={}",
                    now,d.seq,fresh,keys,sprint,w.cmd.brake,w.cmd.speed,w.cmd.side,w.cmd.turn,speedNow);
        w.cmdTick = now;
        if (p != null && said != null) {
			p.displayClientMessage(said.startsWith("walk") ? Component.translatable("message.radaraddon.limb_drive." + said,
					String.format(java.util.Locale.ROOT, "%.1f", w.cmd.speed)) : Component.translatable("message.radaraddon.limb_drive." + said), true);
		}
		return fresh || speedNow > STILL;
	}

	/** The ship's horizontal axis (shipyard frame, unit) nearest the driver's look (shipyard, horizontal); null when not known. */
	@Nullable
	static double[] axisNearest(@Nullable Object ship, @Nullable Vec3 look) {
		if (ship == null || look == null) {
			return null;
		}
		if (Math.abs(look.x) >= Math.abs(look.z)) {
			return new double[] {Math.signum(look.x), 0.0, 0.0};
		}
		return new double[] {0.0, 0.0, Math.signum(look.z)};
	}

	/** Test hook: the legs on the ship of {@code base}. */
	static List<LimbBaseBlockEntity> legs(ServerLevel level, BlockPos base) {
		return LimbWalk.legs(level, base);
	}
}
