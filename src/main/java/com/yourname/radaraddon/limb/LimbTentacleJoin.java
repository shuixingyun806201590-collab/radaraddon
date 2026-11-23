package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * LIMB-PHYS spike (card 2026-11-23-limb-phys-vs-grab, path A; {@code -Dradaraddon.limbPhys=join}, default off): a tentacle
 * that holds another ship holds it by a VS attachment constraint (VsPhysics#grabJoin) - the claw's grip point on the
 * holder's hull, the held point on the other - moved each tick as the claw moves (VsPhysics#grabMove); VS solves it on both
 * bodies in its physics step (equal and opposite). Instead of the HANG anchors (LimbTentacle#publishShipHold), never
 * with them. Every join not renewed within {@link #STALE_TICKS} is removed at the end of the server tick (any way the hold
 * ended: let go, taken apart, a ship gone); all of a level's at server stop. Nothing saved. Server thread. Top-level class.
 */
@Mod.EventBusSubscriber(modid = "radaraddon")
public final class LimbTentacleJoin {
	public static final boolean ON = "join".equalsIgnoreCase(System.getProperty("radaraddon.limbPhys", ""));
	/** Ticks a join lives without being renewed. */
	public static final int STALE_TICKS = 2;
	/** Rigid ends (VS compliance), the rope's slack as the HANG had it (blocks), the force cap per kg of the lighter ship (N/kg: g's). */
	public static final double COMPLIANCE = 1.0e-9, SLACK = 0.2, FORCE_G = 6.0 * 9.81;

	private record Join(int id, long shipA, long shipB, long tick, Vec3 a, Vec3 b) {}
	/** A claw moved less than this (blocks) keeps its constraint as it is. */
	public static final double MOVE_MIN = 0.01;

	private static final Map<ServerLevel, Map<Long, Join>> JOINS = new WeakHashMap<>();
	/** Diagnostics: joins made, removed. */
	private static int made, removed;

	private LimbTentacleJoin() {}

	/**
	 * The tentacle at {@code base} holds ship {@code shipB} at {@code localB} (its shipyard) with its claw at {@code localA}
	 * on its own ship {@code shipA}; {@code lighter}: the lighter ship's mass (kg; the force cap). False: no join (VS refused;
	 * the caller keeps the old way this tick).
	 */
	static boolean hold(ServerLevel level, BlockPos base, long shipA, Vec3 localA, long shipB, Vec3 localB, double lighter) {
		Map<Long, Join> m = JOINS.computeIfAbsent(level, l -> new HashMap<>());
		Join j = m.get(base.asLong());
		long now = level.getGameTime();
		double cap = Double.isFinite(lighter) && lighter > 0.0 ? FORCE_G * lighter : 1.0e7;
		if (j != null && (j.shipA != shipA || j.shipB != shipB)) {
			drop(level, m.remove(base.asLong()));
			j = null;
		}
		if (j == null) {
			int id = VsPhysics.grabJoin(level, shipA, shipB, localA, localB, COMPLIANCE, cap, SLACK);
			if (id < 0) {
				return false;
			}
			made++;
			m.put(base.asLong(), new Join(id, shipA, shipB, now, localA, localB));
			return true;
		}
		// VS 2.3.0-beta.10 accepts updateConstraint (true) but its physics keeps the old ends and length (container scene C,
		// 11-23): a moved claw is a new constraint - the old one removed, a new one made (only when the claw moved MOVE_MIN)
		if (j.a.distanceTo(localA) < MOVE_MIN && j.b.distanceTo(localB) < MOVE_MIN) {
			m.put(base.asLong(), new Join(j.id, shipA, shipB, now, j.a, j.b));
			return true;
		}
		drop(level, m.remove(base.asLong()));
		int id = VsPhysics.grabJoin(level, shipA, shipB, localA, localB, COMPLIANCE, cap, SLACK);
		if (id < 0) {
			return false;
		}
		made++;
		m.put(base.asLong(), new Join(id, shipA, shipB, now, localA, localB));
		return true;
	}

	/** The tentacle at {@code base} lets go (if it held by a join). */
	static void release(ServerLevel level, BlockPos base) {
		Map<Long, Join> m = JOINS.get(level);
		if (m != null) {
			drop(level, m.remove(base.asLong()));
		}
	}

	/** Joins alive now, made and removed so far (diagnostics, tests). */
	public static int[] counts() {
		int alive = 0;
		for (Map<Long, Join> m : JOINS.values()) {
			alive += m.size();
		}
		return new int[] {alive, made, removed};
	}

	private static void drop(ServerLevel level, Join j) {
		if (j != null) {
			VsPhysics.grabDrop(level, j.id);
			removed++;
		}
	}

	@SubscribeEvent
	public static void onTick(TickEvent.LevelTickEvent e) {
		if (e.phase != TickEvent.Phase.END || !(e.level instanceof ServerLevel level)) {
			return;
		}
		Map<Long, Join> m = JOINS.get(level);
		if (m == null || m.isEmpty()) {
			return;
		}
		long now = level.getGameTime();
		for (Iterator<Join> it = m.values().iterator(); it.hasNext();) {
			Join j = it.next();
			if (now - j.tick > STALE_TICKS || j.tick > now) {
				it.remove();
				drop(level, j);
			}
		}
	}

	@SubscribeEvent
	public static void onStop(ServerStoppingEvent e) {
		for (Map.Entry<ServerLevel, Map<Long, Join>> en : JOINS.entrySet()) {
			for (Join j : en.getValue().values()) {
				drop(en.getKey(), j);
			}
		}
		JOINS.clear();
	}
}
