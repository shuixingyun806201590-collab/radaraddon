package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 导弹船机体：蓝图 / slug 含 xgetl。顶层类，禁止内部类型。
 */
public final class DsMissileShipAirframe {

	private static final int TTL = 40;
	private static final ConcurrentHashMap<Long, Boolean> HIT = new ConcurrentHashMap<>();
	private static final ConcurrentHashMap<Long, Long> AT = new ConcurrentHashMap<>();

	private DsMissileShipAirframe() {
	}

	public static boolean named(String raw) {
		return DsMissileShipIdentity.named(raw);
	}

	public static boolean around(ServerLevel sl, VsShipCache.CachedShip ship) {
		if (sl == null || ship == null || ship.id() <= 0L
				|| !VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
			return false;
		}
		long id = ship.id();
		long now = sl.getGameTime();
		Long at = AT.get(id);
		Boolean cached = HIT.get(id);
		if (cached != null && at != null && now - at < TTL) {
			return cached;
		}
		boolean found = scan(sl, id);
		HIT.put(id, found);
		AT.put(id, now);
		return found;
	}

	/**
	 * MS-ID 11-06: current state only (DsMissileShipIdentity). The VS slug and DsPolicyStore's per-id names used to win here and
	 * outlived the blueprint: after an xgetl died, the next TAOV AI built on that pooled id was flown as a missile ship (VLS attacks).
	 */
	private static boolean scan(ServerLevel sl, long shipId) {
		Object vs = VS2ReflectionHelper.getLoadedShipById(sl, shipId);
		if (vs == null) {
			vs = VS2ReflectionHelper.getShipById(sl, shipId);
		}
		var unit = com.yourname.radaraddon.campaign.CampaignRuntime.unit(sl.getServer().overworld(), shipId);
		String campaign = unit == null ? null : unit.blueprint;
		String info = com.yourname.radaraddon.ai.AiInfoName.of(vs);
		String fromBe = DsMissileShipIdentity.needsYardScan(campaign, info) ? schematicName(sl, vs) : "";
		boolean hit = DsMissileShipIdentity.decide(campaign, info, fromBe);
		if (hit) {
			DsPolicyStore.rememberSchematic(shipId, "default", "xgetl"); // what the hull is now (cleared again when TAOV pools it)
		}
		return hit;
	}

	/** TAOV took the hull back (MissileShipReset): the next tenant of this id is judged afresh. */
	public static void forget(long shipId) {
		HIT.remove(shipId);
		AT.remove(shipId);
	}

	private static String schematicName(ServerLevel sl, Object ship) {
		if (sl == null || ship == null) {
			return "";
		}
		AABB yard = VS2ReflectionHelper.getShipyardAABB(ship);
		ServerLevel yardLevel = VS2ReflectionHelper.resolveShipyardLevel(ship, sl);
		if (yardLevel == null) {
			yardLevel = sl;
		}
		String[] hit = {""};
		if (yard != null) {
			ExistingBlockEntities.forEachBox(yardLevel,
					(int) Math.floor(yard.minX) - 2, (int) Math.floor(yard.minY) - 2, (int) Math.floor(yard.minZ) - 2,
					(int) Math.ceil(yard.maxX) + 2, (int) Math.ceil(yard.maxY) + 2, (int) Math.ceil(yard.maxZ) + 2,
					be -> {
						if (hit[0].isEmpty()) {
							String n = schematicNamed(be);
							if (named(n)) {
								hit[0] = n;
							}
						}
					});
		}
		return hit[0];
	}

	private static String schematicNamed(BlockEntity be) {
		if (be == null) {
			return "";
		}
		ResourceLocation id = ForgeRegistries.BLOCKS.getKey(be.getBlockState().getBlock());
		String path = id == null ? "" : id.getPath();
		String cn = be.getClass().getName();
		boolean schematic = path.contains("schematic")
				|| cn.contains("AiSchematic") || cn.contains("AISchematic")
				|| cn.contains("ai_schematic") || cn.contains(".schematic");
		if (!schematic) {
			return named(path) ? path : "";
		}
		try {
			return namedIn(be.saveWithoutMetadata(), 0);
		} catch (Throwable ignored) {
			return named(path) ? path : "";
		}
	}

	private static String namedIn(Tag tag, int depth) {
		if (tag == null || depth > 6) {
			return "";
		}
		byte type = tag.getId();
		if (type == Tag.TAG_STRING) {
			String s = tag.getAsString();
			return named(s) ? s : "";
		}
		if (type == Tag.TAG_COMPOUND) {
			CompoundTag c = (CompoundTag) tag;
			for (String key : c.getAllKeys()) {
				if (skipCatalog(key)) {
					continue;
				}
				String inner = namedIn(c.get(key), depth + 1);
				if (!inner.isEmpty()) {
					return inner;
				}
			}
		}
		return "";
	}

	private static boolean skipCatalog(String key) {
		if (key == null || key.isBlank()) {
			return true;
		}
		String k = key.toLowerCase(Locale.ROOT);
		return k.equals("catalog") || k.equals("available") || k.equals("schematics")
				|| k.contains("catalog") || k.endsWith("list");
	}
}
