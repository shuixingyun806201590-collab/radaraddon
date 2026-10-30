package com.yourname.radaraddon.ai.ship;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.ship.nav.ShipNavBudget;
import com.yourname.radaraddon.ai.ship.nav.ShipNavContact;
import com.yourname.radaraddon.ai.ship.nav.ShipNavMap;
import com.yourname.radaraddon.compat.taov.TaovAirFlightBridge;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The game side of the SH-NAV core for the ship AI (SH-1): one {@link ShipNavBudget} for the server (terrain queries TERRAIN_PER_TICK,
 * search expansions EXPAND_PER_TICK; the card's ceilings, measured need far lower), started at the beginning of every server tick; one
 * {@link ShipNavMap} per world over ShipDepthChart (dropped when the world unloads); and each tick a snapshot of the world's VS hulls
 * (position, velocity, radius = half the larger horizontal side of the shipyard box, kept RADIUS_EVERY ticks) from which every pilot takes
 * its contacts within CONTACT_RANGE. Server thread. Top-level class.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ShipNav {
	static final int TERRAIN_PER_TICK = 512, EXPAND_PER_TICK = 4000;
	static final double CONTACT_RANGE = 800, MIN_RADIUS = 4;
	static final long RADIUS_EVERY = 100;
	static final ShipNavBudget BUDGET = new ShipNavBudget(TERRAIN_PER_TICK, EXPAND_PER_TICK);
	private static final Map<String, ShipNavMap> MAPS = new HashMap<>();
	/** Per world: this tick's hulls as {id, x, z, vx, vz, radius, y} rows. */
	private static final Map<String, List<double[]>> HULLS = new HashMap<>();
	private static final Map<String, Long> HULLS_AT = new HashMap<>();
	private static final Map<Long, double[]> RADIUS = new HashMap<>();

	private ShipNav() {
	}

	@SubscribeEvent
	public static void onServerTick(TickEvent.ServerTickEvent e) {
		if (e.phase == TickEvent.Phase.START) BUDGET.beginTick();
	}

	static ShipNavMap map(ServerLevel l) {
		String world = TaovAirFlightBridge.worldKey(l);
		ShipNavMap m = MAPS.get(world);
		if (m == null) {
			m = new ShipNavMap(new ShipDepthChart(l), l.getSeaLevel());
			MAPS.put(world, m);
		}
		return m;
	}

	/** The hulls of this world this tick (built once a tick, on first use). */
	static List<double[]> hulls(ServerLevel l) {
		String world = TaovAirFlightBridge.worldKey(l);
		long now = l.getGameTime();
		Long at = HULLS_AT.get(world);
		List<double[]> rows = HULLS.get(world);
		if (rows != null && at != null && at == now) return rows;
		rows = new ArrayList<>();
		for (Object ship : VS2ReflectionHelper.getAllShips(l)) {
			long id = VS2ReflectionHelper.getShipId(ship);
			if (id <= 0L || !VS2ReflectionHelper.isShipInDimension(ship, l)) continue;
			Vec3 p = VsPhysics.worldPos(ship);
			if (p == null) continue;
			Vec3 v = VsPhysics.pointVelocity(ship, p);
			rows.add(new double[]{id, p.x, p.z, v == null ? 0 : v.x, v == null ? 0 : v.z, radius(ship, id, now), p.y});
		}
		HULLS.put(world, rows);
		HULLS_AT.put(world, now);
		return rows;
	}

	private static double radius(Object ship, long id, long now) {
		double[] r = RADIUS.get(id);
		if (r != null && now - (long) r[1] < RADIUS_EVERY) return r[0];
		AABB box = VS2ReflectionHelper.getShipyardAABB(ship);
		double rad = box == null ? MIN_RADIUS : Math.max(MIN_RADIUS, Math.max(box.getXsize(), box.getZsize()) / 2);
		if (RADIUS.size() > 4096) RADIUS.clear();
		RADIUS.put(id, new double[]{rad, now});
		return rad;
	}

	/**
	 * The contacts of hull {@code sid} at (x, z): every other hull within CONTACT_RANGE, {@code friendly} when the ship AI flies it,
	 * {@code member} when it sails in the same fleet ({@code fleet} holds the fleet's ship ids, may be null).
	 */
	static List<ShipNavContact> contacts(ServerLevel l, long sid, double x, double z, List<Long> fleet) {
		List<ShipNavContact> out = new ArrayList<>();
		for (double[] h : hulls(l)) {
			long id = (long) h[0];
			if (id == sid || Math.hypot(h[1] - x, h[2] - z) > CONTACT_RANGE) continue;
			boolean member = fleet != null && fleet.contains(id);
			out.add(new ShipNavContact().set(id, h[1], h[2], h[3], h[4], h[5], member || ShipDriver.flies(id), member));
		}
		return out;
	}

	@SubscribeEvent
	public static void onUnload(LevelEvent.Unload e) {
		if (e.getLevel() instanceof ServerLevel l) {
			String world = TaovAirFlightBridge.worldKey(l);
			MAPS.remove(world);
			ShipDepth.forget(l);
			HULLS.remove(world);
			HULLS_AT.remove(world);
		}
	}

	@SubscribeEvent
	public static void onStop(ServerStoppingEvent e) {
		MAPS.clear();
		HULLS.clear();
		HULLS_AT.clear();
		RADIUS.clear();
	}
}
