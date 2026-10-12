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
		if (raw == null || raw.isBlank()) {
			return false;
		}
		String s = raw.toLowerCase(Locale.ROOT).trim();
		int cut = Math.max(s.lastIndexOf('/'), s.lastIndexOf(':'));
		if (cut >= 0 && cut < s.length() - 1) {
			s = s.substring(cut + 1);
		}
		if (s.equals("xgetl") || s.equals("default-xgetl")) {
			return true;
		}
		int dash = s.lastIndexOf('-');
		return dash > 0 && s.substring(dash + 1).equals("xgetl");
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
		if (sl.getGameTime() % 80L == 0L) {
			// #region agent log
			Object vs = VS2ReflectionHelper.getLoadedShipById(sl, id);
			if (vs == null) {
				vs = VS2ReflectionHelper.getShipById(sl, id);
			}
			com.yourname.radaraddon.ai.AiMissileDbg.log("A", "DsMissileShipAirframe.java:scan",
					found ? "hit" : "miss",
					"{\"id\":" + id
							+ ",\"found\":" + found
							+ ",\"name\":\"" + com.yourname.radaraddon.ai.AiMissileDbg.esc(DsPolicyStore.hostName(id))
							+ "\",\"slug\":\"" + com.yourname.radaraddon.ai.AiMissileDbg.esc(DsPolicyStore.hostSlug(id))
							+ "\",\"vs\":\"" + com.yourname.radaraddon.ai.AiMissileDbg.esc(VS2ReflectionHelper.getShipSlug(vs))
							+ "\"}");
			// #endregion
		}
		return found;
	}

	private static boolean scan(ServerLevel sl, long shipId) {
		if (named(DsPolicyStore.hostName(shipId)) || named(DsPolicyStore.hostSlug(shipId))) {
			return true;
		}
		Object vs = VS2ReflectionHelper.getLoadedShipById(sl, shipId);
		if (vs == null) {
			vs = VS2ReflectionHelper.getShipById(sl, shipId);
		}
		if (named(VS2ReflectionHelper.getShipSlug(vs))) {
			DsPolicyStore.rememberSchematic(shipId, "default", "xgetl");
			return true;
		}
		String fromBe = schematicName(sl, vs);
		if (named(fromBe)) {
			DsPolicyStore.rememberSchematic(shipId, "default", "xgetl");
			return true;
		}
		return false;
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
