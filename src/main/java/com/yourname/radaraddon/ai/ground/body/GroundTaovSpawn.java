package com.yourname.radaraddon.ai.ground.body;

import com.verr1.taov.blocks.ai_spawner.AIVehicleUnit;
import com.verr1.taov.foundation.ai.targeting.AITargetingTypes;
import com.verr1.taov.foundation.data.battles.AIVehicleBlackboard;
import com.verr1.taov.unstable.management.AISpawnResult;
import com.verr1.taov.util.TaovAISpawningUtils;
import com.yourname.radaraddon.arena.TaovAiBridge;
import com.yourname.radaraddon.campaign.CampaignBodies;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/**
 * GV-9 phase 2: a ground AI tank hull comes from the player-saved TAOV AI schematic ({@code default:T72}, bundled in the jar), spawned
 * through TAOV's own API — the call {@code /cai spawn} and the campaign aircraft use ({@code CampaignBodies.materialize}). TAOV places the
 * blocks, BE data and glue; GV then assembles the CBC mount and drives everything (no TAOV cannon controller, no TAOV helm in the
 * blueprint). Top-level class.
 */
public final class GroundTaovSpawn {
	public static final String T72 = "default:T72";
	/** GV-16: the IFVs, exported by tools/ai/ifv_blueprint.py gen from the same block lists as ground_blueprints/ifv(_wheeled).nbt. */
	public static final String IFV = "default:IFV", IFV_WHEELED = "default:IFVW";
	static final String TEAM = "gv_ground";

	private GroundTaovSpawn() {
	}

	/** The TAOV schematic of a GV blueprint name, or null (no TAOV twin: built by the old place-and-assemble path). */
	public static String keyFor(String blueprint) {
		return switch (blueprint) {
			case "ifv8" -> "radaraddon:ifv8";
			case "truck", "n54", "n90m", "z90m", "n1000" -> "radaraddon:" + blueprint;
			case "t72" -> T72;
			case "ifv" -> IFV;
			case "ifv_wheeled" -> IFV_WHEELED;
			default -> null;
		};
	}

	/** The bundled schematic is known to TAOV (its unit list is loaded). */
	public static boolean available(String key) {
		return CampaignBodies.find(key) != null;
	}

	/** Spawns {@code key} at {@code pos}; {@code out[0]} gets the ship id. Returns null when TAOV accepted it, else why not. */
	static String spawn(ServerLevel level, String key, Vec3 pos, long[] out) {
        return spawn(level, key, pos, out, null);
    }

    static String spawn(ServerLevel level, String key, Vec3 pos, long[] out, String alliedTeam) {
		AIVehicleUnit template = CampaignBodies.find(key);
		if (template == null) {
			return "TAOV 没有蓝图 " + key;
		}
		if (!TaovAiBridge.ensurePoolSlot(level)) {
			return "TAOV AI 池没有空位";
		}
		AIVehicleBlackboard bb = AIVehicleBlackboard.getDefault();
		bb.namespace = template.namespace;
		bb.name = template.name;
		bb.type = template.vehicleType;
		bb.profession = template.profession;
		bb.strength = template.strengthReference;
		bb.team = TEAM;
		bb.dropLoots = false;
		bb.maxTime = -1;
		bb.isInBattle = false;
		bb.isFriendly = false;
        if (alliedTeam != null) {
            bb.team = alliedTeam;
            bb.isFriendly = true;
            bb.hired = true;
            bb.allies = com.yourname.radaraddon.radionet.AirSupportIdentity.withAlly(bb.allies, alliedTeam);
        }
		bb.targetingType = AITargetingTypes.NORMAL;
		bb.generateDistance = 4000;
		AISpawnResult r;
		com.yourname.radaraddon.compat.taov.TaovBuildScope.enter(level); // 11-06: no neighbour shape updates / TAOV debug lines while it builds
		long started = System.nanoTime();
		try {
			r = TaovAISpawningUtils.spawnVehicleFromUnit(template, pos, level, bb);
		} finally {
			com.yourname.radaraddon.compat.taov.TaovBuildScope.exit(level);
            long us=(System.nanoTime()-started)/1000;
            if (us>=5000) com.yourname.radaraddon.RadarAddonMod.LOGGER.info("[Assembly89] ground={} spawnUs={}",key,us);
		}
		if (r == null || r.status != AISpawnResult.Status.SUCCESS || r.id <= 0) {
			return "TAOV 拒绝生成（" + (r == null ? "null" : r.status) + "）";
		}
		out[0] = r.id;
		return null;
	}
}
