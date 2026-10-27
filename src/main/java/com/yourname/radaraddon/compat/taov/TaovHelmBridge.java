package com.yourname.radaraddon.compat.taov;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.fml.ModList;

import java.lang.reflect.Method;
import java.util.function.Consumer;

/**
 * Takes a TAOV warship's helm for the ship AI (SH-1): writes thrust (target forward speed, m/s) and pivot (target yaw rate, rad/s) to every
 * {@code ai_helm} of the hull and mutes its {@code naval_navigator} (AINavalBlockEntity: every AI tick its tickHelm() writes the same two
 * numbers, so it must stop). Reflection through the hull's AIBlockNetwork, no TAOV types at compile time (decompiled 0.7.21: AIHelmBlockEntity
 * setThrust / setPivot / frontLocal / leftLocal / actualDrive / actualPivot; TaovAIBase setShouldAITick / shouldAITick).
 * <p>The S0 rules of {@link TaovAirFlightBridge} (TK-006): write first, mute only once a helm took the numbers (else TAOV keeps steering and
 * the refusal is logged); one stick per hull through {@link TaovPilotAuthority}; the first takeover records whether the navigator ran
 * (TaovFlightSnapshot.airTicking holds it here) and the release puts that back. A navigator that never ran gets the helm zeroed instead (no
 * one else will write it). TAOV's onSpawn switches the navigator back on for a pooled hull handed out again: the AI's every-tick write mutes
 * it again. Top-level class; the visitors are top-level classes too (TaovHelmWrite, TaovTickSwitch, TaovHelmProbe).
 */
public final class TaovHelmBridge {
	private static final String TAOV = "taov_core";
	private static final String NET = "com.verr1.taov.unstable.valkyrienskies.attachments.AIBlockNetwork";
	private static final String NAVAL = "com.verr1.taov.blocks.ai_naval.AINavalBlockEntity";
	private static final String HELM = "com.verr1.taov.blocks.ai_helm.AIHelmBlockEntity";
	private static final String V3DC = "org.joml.Vector3dc";

	private static boolean resolved, present;
	private static Method networkGet, forEachObject, setThrust, setPivot, frontLocal, leftLocal, actualDrive, actualPivot;
	private static Method navalMute, navalTicking, vx, vy, vz;
	private static Class<?> navalClz, helmClz;

	private TaovHelmBridge() {
	}

	public static boolean available() {
		return ensure();
	}

	/**
	 * Steer the hull: thrust / pivot to every ai_helm, then the navigator muted and the lease committed for {@code owner}. False when nothing
	 * was written (TAOV absent, fake level, no network, no helm): TAOV keeps the hull and the refusal is logged.
	 */
	public static boolean drive(ServerLevel level, Object ship, TaovPilotOwner owner, double thrust, double pivot) {
		Object net = network(level, ship, owner);
		if (net == null) return false;
		long sid = VS2ReflectionHelper.getShipId(ship);
		String world = TaovAirFlightBridge.worldKey(level);
		TaovFlightSnapshot snap = TaovPilotAuthority.held(world, sid) ? null : snapshot(net);
		TaovHelmWrite w = new TaovHelmWrite(setThrust, setPivot, finite(thrust), finite(pivot));
		visit(net, helmClz, w);
		if (w.written == 0) {
			TaovPilotAuthority.refused(world, sid, owner, level.getGameTime(), "船上没有可写的 ai_helm");
			return false;
		}
		visit(net, navalClz, new TaovTickSwitch(navalMute, Boolean.FALSE));
		TaovPilotAuthority.commit(world, sid, owner, level.getGameTime(), snap, "helm");
		return true;
	}

	/**
	 * The first helm's {front x, y, z, up x, y, z, smoothed thrust, smoothed pivot} (ship-local unit vectors; NaN where a getter is missing),
	 * or null without TAOV / network / helm. Up is the helm's pivot axis: a positive pivot turns the hull positively about it.
	 */
	public static double[] probe(ServerLevel level, Object ship) {
		if (!ensure() || level == null || ship == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return null;
		Object net = rawNetwork(ship);
		if (net == null) return null;
		TaovHelmProbe p = new TaovHelmProbe(frontLocal, leftLocal, actualDrive, actualPivot, vx, vy, vz);
		visit(net, helmClz, p);
		if (p.front == null) return null;
		double[] up = p.up == null ? new double[]{Double.NaN, Double.NaN, Double.NaN} : p.up;
		return new double[]{p.front[0], p.front[1], p.front[2], up[0], up[1], up[2], p.drive, p.pivot};
	}

	/** Ends {@code owner}'s lease (anyone else holding the hull: refused, nothing undone) and gives the hull back to TAOV. */
	public static boolean release(ServerLevel level, Object ship, TaovPilotOwner owner) {
		if (!ensure() || level == null || ship == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return false;
		String world = TaovAirFlightBridge.worldKey(level);
		long sid = VS2ReflectionHelper.getShipId(ship);
		TaovPilotLease held = TaovPilotAuthority.holder(world, sid);
		if (held == null || owner != null && held.owner != owner) {
			if (held != null) TaovPilotAuthority.release(world, sid, owner, level.getGameTime(), "");
			return false;
		}
		TaovPilotLease lease = TaovPilotAuthority.release(world, sid, owner, level.getGameTime(), owner == null ? "旧调用" : owner.label + " 放手");
		return restore(ship, lease == null ? null : lease.snapshot);
	}

	/** A hull whose lease expired (TaovPilotTick): the lease is already out of the book. */
	public static boolean restoreExpired(ServerLevel level, Object ship, TaovPilotLease lease) {
		if (!ensure() || level == null || ship == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return false;
		return restore(ship, lease == null ? null : lease.snapshot);
	}

	/** The navigator ticks again as before the takeover; one that never ran stays off and the helm is zeroed (nobody else writes it). */
	private static boolean restore(Object ship, TaovFlightSnapshot snap) {
		Object net = rawNetwork(ship);
		if (net == null) return false;
		boolean tick = snap == null || snap.airTicking == null || snap.airTicking;
		visit(net, navalClz, new TaovTickSwitch(navalMute, tick));
		if (!tick) visit(net, helmClz, new TaovHelmWrite(setThrust, setPivot, 0.0, 0.0));
		return true;
	}

	private static TaovFlightSnapshot snapshot(Object net) {
		TaovTickSwitch read = new TaovTickSwitch(navalTicking, null);
		if (navalTicking != null) visit(net, navalClz, read);
		return new TaovFlightSnapshot(Double.NaN, Double.NaN, null, read.seen ? read.ticking : null);
	}

	private static Object network(ServerLevel level, Object ship, TaovPilotOwner owner) {
		if (!ensure() || level == null || ship == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return null;
		Object net = rawNetwork(ship);
		if (net == null) {
			TaovPilotAuthority.refused(TaovAirFlightBridge.worldKey(level), VS2ReflectionHelper.getShipId(ship), owner, level.getGameTime(), "船上没有 TAOV AI 网络");
		}
		return net;
	}

	private static Object rawNetwork(Object ship) {
		Object loaded = VS2ReflectionHelper.asLoadedServerShip(ship);
		if (loaded == null) loaded = ship;
		try {
			return networkGet.invoke(null, loaded);
		} catch (Throwable t) {
			return null;
		}
	}

	private static void visit(Object net, Class<?> type, Consumer<Object> op) {
		if (net == null || type == null || forEachObject == null) return;
		try {
			forEachObject.invoke(net, type, op);
		} catch (Throwable ignored) {
		}
	}

	private static double finite(double v) {
		return Double.isFinite(v) ? v : 0.0;
	}

	private static synchronized boolean ensure() {
		if (resolved) return present;
		resolved = true;
		if (!ModList.get().isLoaded(TAOV)) return present = false;
		try {
			Class<?> netClz = Class.forName(NET);
			Class<?> serverShip = Class.forName("org.valkyrienskies.core.api.ships.ServerShip");
			networkGet = netClz.getMethod("get", serverShip);
			forEachObject = netClz.getMethod("forEachObject", Class.class, Consumer.class);
			helmClz = Class.forName(HELM);
			setThrust = helmClz.getMethod("setThrust", double.class);
			setPivot = helmClz.getMethod("setPivot", double.class);
			frontLocal = helmClz.getMethod("frontLocal");
			leftLocal = optional(helmClz, "leftLocal");
			actualDrive = optional(helmClz, "actualDrive");
			actualPivot = optional(helmClz, "actualPivot");
			Class<?> v3dc = Class.forName(V3DC);
			vx = v3dc.getMethod("x");
			vy = v3dc.getMethod("y");
			vz = v3dc.getMethod("z");
			navalClz = Class.forName(NAVAL);
			navalMute = navalClz.getMethod("setShouldAITick", boolean.class);
			navalTicking = optional(navalClz, "shouldAITick");
			present = true;
		} catch (Throwable t) {
			present = false;
		}
		return present;
	}

	private static Method optional(Class<?> clz, String name) {
		try {
			return clz.getMethod(name);
		} catch (Throwable t) {
			return null;
		}
	}
}
