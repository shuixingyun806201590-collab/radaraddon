package com.yourname.radaraddon.grapple;

import com.yourname.radaraddon.vehicle.wheel.WheelVec;
import com.yourname.radaraddon.vs2.TetherLink;
import com.yourname.radaraddon.vs2.TetherRegistry;
import com.yourname.radaraddon.vs2.TetherReport;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicLong;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * GRP-1 main-thread rope manager (server, top-level). Every level tick, after the live check, for each rope: ships by
 * cached id ({@code loadedShipById}, never {@code shipAt}); which end is fixed ({@code wake} false or VS static); the
 * winch (pause on a stale report, ramp, slow-down, adopt a real slip, restart from 0 while paid out); the 550 break on
 * the physics distance (main-thread distance every 20 ticks when the report is stale); which ship computes it (hook's,
 * else cannon's, else nobody; a switch withdraws first and publishes a tick later); the link with the share count; the
 * inducers of both moving ends. Deleted / pooled ships come through a concurrent queue (the VS hooks fire on their own
 * thread). Server-wide limit {@link TetherMath#MAX_TETHERS}; cleared when the server stops. TK-020.
 */
@Mod.EventBusSubscriber(modid = com.yourname.radaraddon.RadarAddonMod.MOD_ID)
public final class GrappleTethers {
	private GrappleTethers() {}

	private static final Map<Long, GrappleTether> TETHERS = new LinkedHashMap<>();
	private static final ConcurrentLinkedQueue<Long> GONE = new ConcurrentLinkedQueue<>();
	private static final AtomicLong NEXT = new AtomicLong(1);
	private static volatile boolean hooked;

	private static synchronized void hookShipEvents() {
		if (hooked) return;
		hooked = true;
		VsPhysics.onShipDeleting(ship -> {
			long id = VsPhysics.shipId(ship);
			if (id > 0) GONE.add(id);                                         // any thread: queue only
		});
		VsPhysics.onShipPooled(id -> {
			if (id > 0) GONE.add(id);
		});
	}

	public static int count() {
		return TETHERS.size();
	}

	public static List<GrappleTether> all() {
		return new ArrayList<>(TETHERS.values());
	}

	@Nullable
	public static GrappleTether get(long id) {
		return TETHERS.get(id);
	}

	/**
	 * A new rope between end A (cannon side) and end B (hook side); ship 0 means the point is in the world. Null with a
	 * reason in {@code why[0]} when refused: the server-wide limit, both ends on one ship, or no ship at all.
	 */
	@Nullable
	public static GrappleTether add(ServerLevel level, long shipA, WheelVec localA, long shipB, WheelVec localB, double tmax,
			String kind, String[] why) {
		if (!VsPhysics.isLiveLevel(level)) return refuse(why, "not a live level");
		if (TETHERS.size() >= TetherMath.MAX_TETHERS) return refuse(why, "server limit of " + TetherMath.MAX_TETHERS + " ropes");
		if (shipA > 0 && shipA == shipB) return refuse(why, "both ends on one ship");
		if (shipA <= 0 && shipB <= 0) return refuse(why, "no ship at either end");
		Vec3 a = world(level, shipA, localA), b = world(level, shipB, localB);
		if (a == null || b == null) return refuse(why, "ship not loaded");
		double d = a.distanceTo(b);
		if (TetherMath.breaks(d)) return refuse(why, "beyond " + (int) TetherMath.BREAK_DISTANCE + " blocks");
		hookShipEvents();
		GrappleTether t = new GrappleTether(NEXT.getAndIncrement(), VsPhysics.levelDimension(level), shipA, localA, shipB, localB,
				d, tmax, kind);
		TETHERS.put(t.id, t);
		return t;
	}

	private static GrappleTether refuse(String[] why, String reason) {
		if (why != null && why.length > 0) why[0] = reason;
		return null;
	}

	/** Lets go of a rope (the winch and the physics forget it at once); a cannon rope's hook is lost with it. */
	public static boolean remove(long id, String reason) {
		GrappleTether t = TETHERS.remove(id);
		if (t == null) return false;
		TetherRegistry.forgetRope(id);
		if (t.hookUuid != null && t.level != null) {
			Entity hook = t.level.getEntity(t.hookUuid);
			if (hook != null && hook.isAlive()) hook.discard();
		}
		System.out.println("[RadarGrapple] rope " + id + " (" + t.kind + ") let go: " + reason);
		return true;
	}

	/** The cannon fired again (one cannon, one rope) or was released. */
	public static void releaseCannon(java.util.UUID cannon, String reason) {
		for (GrappleTether t : new ArrayList<>(TETHERS.values())) {
			if (cannon.equals(t.cannonUuid)) remove(t.id, reason);
		}
	}

	/** The hook entity of a rope left the world. */
	public static void hookGone(java.util.UUID hook, String reason) {
		for (GrappleTether t : new ArrayList<>(TETHERS.values())) {
			if (hook.equals(t.hookUuid)) remove(t.id, reason);
		}
	}

	public static int clear(String reason) {
		int n = TETHERS.size();
		for (Long id : new ArrayList<>(TETHERS.keySet())) remove(id, reason);
		return n;
	}

	@SubscribeEvent
	public static void onLevelTick(TickEvent.LevelTickEvent e) {
		if (e.phase != TickEvent.Phase.END || !(e.level instanceof ServerLevel level) || !VsPhysics.isLiveLevel(level)) return;
		// drain the deleted / pooled ships first, also with no rope: a queue left to grow would let go of a new rope on a
		// reused (pooled AI) ship id on its first tick (A-review item 3)
		Set<Long> gone = null;
		for (Long id; (id = GONE.poll()) != null; ) {
			if (gone == null) gone = new HashSet<>();
			gone.add(id);
		}
		if (gone != null) {
			for (Long ship : gone) TetherRegistry.forgetShip(ship);
			for (GrappleTether t : new ArrayList<>(TETHERS.values())) {
				if (gone.contains(t.shipA) || gone.contains(t.shipB)) remove(t.id, "ship deleted or pooled");
			}
		}
		if (TETHERS.isEmpty()) return;
		long gameTime = level.getGameTime();                                   // per level: one count per server tick, not per dimension
		String dim = VsPhysics.levelDimension(level);
		Map<Long, Integer> ropesOn = new HashMap<>();
		for (GrappleTether t : TETHERS.values()) {
			if (!dim.equals(t.dimension)) continue;
			if (t.shipA > 0) ropesOn.merge(t.shipA, 1, Integer::sum);
			if (t.shipB > 0) ropesOn.merge(t.shipB, 1, Integer::sum);
		}
		long now = System.nanoTime();
		for (Iterator<GrappleTether> it = new ArrayList<>(TETHERS.values()).iterator(); it.hasNext(); ) {
			GrappleTether t = it.next();
			if (dim.equals(t.dimension)) tick(level, t, now, gameTime, ropesOn);
		}
	}

	private static void tick(ServerLevel level, GrappleTether t, long now, long gameTime, Map<Long, Integer> ropesOn) {
		long t0 = System.nanoTime();
		Entity hook = null;
		if (t.cannonUuid != null) {
			// cannon rope: the cannon end follows the aimed muzzle; cannon or hook gone, or the struck block knocked out, lets go
			Entity cannon = level.getEntity(t.cannonUuid);
			if (!(cannon instanceof PitchOrientedContraptionEntity poce) || !cannon.isAlive() || t.muzzleLocal == null) {
				remove(t.id, "cannon removed, disassembled or unloaded");
				return;
			}
			hook = t.hookUuid == null ? null : level.getEntity(t.hookUuid);
			if (hook == null || !hook.isAlive()) {
				remove(t.id, "hook gone");
				return;
			}
			if ((gameTime + t.id) % 20 == 0 && blockGone(level, t.hookBlock)) {
				remove(t.id, "the hooked block was knocked out");
				return;
			}
			Vec3 m = poce.toGlobalVector(t.muzzleLocal, 1.0F);
			t.localA = new WheelVec(m.x, m.y, m.z);
		}
		Object sa = t.shipA > 0 ? VsPhysics.loadedShipById(level, t.shipA) : null;
		Object sb = t.shipB > 0 ? VsPhysics.loadedShipById(level, t.shipB) : null;
		if ((t.shipA > 0 && sa == null) || (t.shipB > 0 && sb == null)) {
			remove(t.id, "ship unloaded or missing");
			return;
		}
		boolean fixedA = sa == null || !VsPhysics.wake(sa) || VsPhysics.isStaticNow(sa);
		boolean fixedB = sb == null || !VsPhysics.wake(sb) || VsPhysics.isStaticNow(sb);
		// winch (TK-020 invariant 6)
		TetherReport rep = TetherRegistry.reportOf(t.id);
		long age = rep == null ? -1 : now - rep.nanos();
		boolean stalled = TetherMath.stalled(age);
		double slip = stalled ? Double.NaN : TetherMath.slipped(rep.effectiveLength(), rep.baseLength());
		t.speed = TetherMath.reelSpeed(t.speed, t.length, stalled || TetherMath.payingOut(slip, t.length, t.speed));
		t.length = TetherMath.nextLength(t.length, t.speed, slip);
		if (!stalled) {
			t.distance = rep.distance();
			if (rep.nanos() != t.lastReportNanos) {
				t.lastReportNanos = rep.nanos();
				t.physUsSum += rep.micros();
				t.physUsMax = Math.max(t.physUsMax, rep.micros());
				t.physCount++;
			}
		} else if ((gameTime + t.id) % 20 == 0) {
			Vec3 a = world(level, t.shipA, t.localA), b = world(level, t.shipB, t.localB);
			if (a != null && b != null) t.distance = a.distanceTo(b);
		}
		if (TetherMath.breaks(t.distance)) {
			remove(t.id, "stretched beyond " + (int) TetherMath.BREAK_DISTANCE + " blocks");
			return;
		}
		// fixed ship ends: world point when it becomes fixed, then every 20 ticks
		boolean refresh = (gameTime + t.id) % 20 == 0;
		if (fixedA) {
			if (t.shipA <= 0) t.worldA = t.localA;
			else if (t.worldA == null || !t.wasFixedA || refresh) t.worldA = vec(world(level, t.shipA, t.localA));
		}
		if (fixedB) {
			if (t.shipB <= 0) t.worldB = t.localB;
			else if (t.worldB == null || !t.wasFixedB || refresh) t.worldB = vec(world(level, t.shipB, t.localB));
		}
		t.wasFixedA = fixedA;
		t.wasFixedB = fixedB;
		// who computes (TK-020 invariant 2); a switch withdraws now and publishes next tick
		int end = TetherMath.computeEnd(fixedA, fixedB);
		long ship = end == TetherMath.END_HOOK ? t.shipB : end == TetherMath.END_CANNON ? t.shipA : 0;
		boolean publish = true;
		if (ship != t.computeShip) {
			if (t.computeShip > 0) {
				TetherRegistry.withdraw(t.computeShip, t.id);
				publish = ship <= 0;                                           // handover gap of one tick
				t.computeShip = 0;
			}
			if (publish) t.computeShip = ship;
		}
		if (publish && ship > 0) {
			TetherLink link;
			if (end == TetherMath.END_HOOK) {
				int share = TetherMath.share(ropesOn.getOrDefault(t.shipB, 0), fixedA ? 0 : ropesOn.getOrDefault(t.shipA, 0));
				link = fixedA ? new TetherLink(t.id, t.shipB, t.localB, 0, null, t.worldA, t.length, t.speed, t.tmax, share, now)
						: new TetherLink(t.id, t.shipB, t.localB, t.shipA, t.localA, null, t.length, t.speed, t.tmax, share, now);
			} else {
				int share = TetherMath.share(ropesOn.getOrDefault(t.shipA, 0), 0);
				link = new TetherLink(t.id, t.shipA, t.localA, 0, null, t.worldB, t.length, t.speed, t.tmax, share, now);
			}
			if (link.fixedWorld != null || !link.otherFixed()) TetherRegistry.publish(link);
		}
		if (!fixedA) {
			VsPhysics.tetherController(sa);
			TetherRegistry.touch(t.shipA, now);
		}
		if (!fixedB) {
			VsPhysics.tetherController(sb);
			TetherRegistry.touch(t.shipB, now);
		}
		if (hook != null) placeHook(t, hook, fixedA, fixedB);
		long ns = System.nanoTime() - t0;
		t.mainNsSum += ns;
		t.mainNsMax = Math.max(t.mainNsMax, ns);
		if (t.mainCount >= 20) {
			t.mainNsMaxWarm = Math.max(t.mainNsMaxWarm, ns);
			if (ns > 200_000L) t.mainOver200us++;
		}
		t.mainCount++;
		if (t.log) log(t, rep, sa, sb, gameTime);
	}

	/** The struck block became air or lost its collision box (only read in a loaded chunk; an unloaded one is the ship / chunk rule's). */
	static boolean blockGone(ServerLevel level, @Nullable BlockPos p) {
		if (p == null || level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null) return false;
		BlockState s = level.getBlockState(p);
		return s.isAir() || s.getCollisionShape(level, p).isEmpty();
	}

	/** The anchored hook sits where the physics last put its end (no transform call per tick); a world-anchored hook stays put. */
	private static void placeHook(GrappleTether t, Entity hook, boolean fixedA, boolean fixedB) {
		Vec3 at = null;
		TetherReport r = TetherRegistry.reportOf(t.id);
		if (t.shipB <= 0) {
			at = new Vec3(t.localB.x, t.localB.y, t.localB.z);
		} else if (r != null) {
			at = t.computeShip == t.shipB ? new Vec3(r.ax(), r.ay(), r.az()) : new Vec3(r.bx(), r.by(), r.bz());
		} else if (t.worldB != null) {
			at = new Vec3(t.worldB.x, t.worldB.y, t.worldB.z);
		}
		if (at != null && Double.isFinite(at.x + at.y + at.z)) hook.setPos(at.x, at.y, at.z);
	}

	/** World point of an end: the point itself on the ground, else the ship's simulation transform (4 reflective calls - not per tick). */
	@Nullable
	static Vec3 world(ServerLevel level, long ship, WheelVec local) {
		if (local == null) return null;
		Vec3 p = new Vec3(local.x, local.y, local.z);
		if (ship <= 0) return p;
		Object s = VsPhysics.loadedShipById(level, ship);
		return s == null ? null : VsPhysics.pointToWorld(s, p, false);
	}

	@Nullable
	private static WheelVec vec(@Nullable Vec3 v) {
		return v == null ? null : new WheelVec(v.x, v.y, v.z);
	}

	/** A3 log line per tick for {@code /radar_grapple log}: distance, tension, lengths, both ends, spin and heel of both ships. */
	private static void log(GrappleTether t, @Nullable TetherReport rep, @Nullable Object sa, @Nullable Object sb, long gameTime) {
		StringBuilder s = new StringBuilder(160);
		s.append("[RadarGrappleLog] rope=").append(t.id).append(" tick=").append(gameTime)
				.append(String.format(java.util.Locale.ROOT, " d=%.3f L=%.3f v=%.2f", t.distance, t.length, t.speed));
		if (rep != null) {
			s.append(String.format(java.util.Locale.ROOT, " T=%.0f cap=%.0f Leff=%.3f a=(%.2f,%.2f,%.2f) b=(%.2f,%.2f,%.2f) us=%.1f",
					rep.tension(), rep.tcap(), rep.effectiveLength(), rep.ax(), rep.ay(), rep.az(), rep.bx(), rep.by(), rep.bz(), rep.micros()));
		}
		for (Object ship : new Object[] {sa, sb}) {
			if (ship == null) continue;
			Vec3 w = VsPhysics.angularVelocity(ship), p = VsPhysics.worldPos(ship);
			org.joml.Vector3d up = VsPhysics.rotation(ship).transform(new org.joml.Vector3d(0, 1, 0));
			double heel = Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, up.y))));
			s.append(String.format(java.util.Locale.ROOT, " | ship=%d pos=(%.2f,%.2f,%.2f) w=%.3f heel=%.1f", VsPhysics.shipId(ship),
					p.x, p.y, p.z, w.length(), heel));
		}
		System.out.println(s);
	}

	@SubscribeEvent
	public static void onServerStopped(ServerStoppedEvent e) {
		TETHERS.clear();
		GrappleCannons.clear();
		GONE.clear();
		TetherRegistry.clear();
	}
}
