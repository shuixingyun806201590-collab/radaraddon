package com.yourname.radaraddon.vs2;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * PERF-PHYS 11-06: reads every ship once when the light sampler records a PhysTPS incident (at most every 90 s), so the report names
 * hull ids and blueprints (PhysSuspectRank). Server thread only (PhysicsDiagCommands tick). Reads only: no forces, no static changes.
 */
public final class PhysLowTpsSuspects {
	private PhysLowTpsSuspects() {}

	/** Force totals at the previous 5 s sample (ShipForceLedger accumulates in light mode). */
	private static Map<Long, Integer> lastForces = Map.of();

	/** Called at each light 5 s sample: forces in the window since the previous sample per ship. */
	static Map<Long, Integer> forceWindow() {
		Map<Long, Integer> now = ShipForceLedger.totals();
		Map<Long, Integer> prev = lastForces;
		lastForces = now;
		Map<Long, Integer> out = new java.util.HashMap<>(now.size() * 2);
		for (Map.Entry<Long, Integer> e : now.entrySet()) {
			int p = prev.getOrDefault(e.getKey(), 0);
			int v = e.getValue() >= p ? e.getValue() - p : e.getValue(); // heavy telemetry reset the ledger in between
			if (v > 0) out.put(e.getKey(), v);
		}
		return out;
	}

	public static List<PhysSuspectRow> collect(MinecraftServer server, Map<Long, Integer> forces) {
		List<PhysSuspectRow> rows = new ArrayList<>();
		if (server == null) return rows;
		Set<Long> seen = new HashSet<>();
		ServerLevel overworld = server.overworld();
		for (ServerLevel level : server.getAllLevels()) {
			if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) continue;
			List<Object> ships;
			try {
				ships = VsPhysics.allShips(level);
			} catch (RuntimeException e) {
				continue;
			}
			if (ships == null) continue;
			for (Object ship : ships) {
				long id = VsPhysics.shipId(ship);
				if (id <= 0 || !seen.add(id)) continue;
				if (VsPhysics.knownElsewhere(level, ship)) { seen.remove(id); continue; } // listed again from its own level
				try {
					rows.add(row(level, overworld, ship, id, forces));
				} catch (RuntimeException ignored) {
					// one odd ship must not hide the others
				}
			}
		}
		return rows;
	}

	private static PhysSuspectRow row(ServerLevel level, ServerLevel overworld, Object ship, long id, Map<Long, Integer> forces) {
		Vec3 p = VsPhysics.worldPos(ship);
		AABB box = VsPhysics.localBounds(ship);
		double vol = box == null ? Double.NaN : box.getXsize() * box.getYsize() * box.getZsize();
		double near = Double.NaN;
		if (p != null) for (ServerPlayer pl : level.players()) {
			double d = pl.position().distanceTo(p);
			if (!(d >= near)) near = d;
		}
		String name = VsPhysics.shipName(ship);
		var unit = com.yourname.radaraddon.campaign.CampaignRuntime.unit(overworld, id);
		if (unit != null && unit.blueprint != null && !unit.blueprint.isEmpty()) name = unit.blueprint;
		return new PhysSuspectRow(id, name == null ? "" : name, VsPhysics.mass(ship), vol, forces == null ? 0 : forces.getOrDefault(id, 0),
				VsPhysics.isStaticNow(ship), com.yourname.radaraddon.arena.TaovAiBridge.pooled(id), near, p == null ? Double.NaN : p.y);
	}
}
