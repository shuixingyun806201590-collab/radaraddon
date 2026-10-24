package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;

/**
 * noxes / noxes2 / noxes-FOX2 / noxes-FOX2-2 / noxes-FOX3 / noxes-FOX3-2 对打：按蓝图名互认为敌，不走同队 IFF。顶层类，勿写内部类型。
 */
public final class DsNoxesSpar {

	private static final ConcurrentHashMap<Long, String> LABEL = new ConcurrentHashMap<>();
	private static final ConcurrentHashMap<Long, Long> LABEL_AT = new ConcurrentHashMap<>();
	private static long LAST_SPAR_LOG;

	private DsNoxesSpar() {
	}

	public static boolean rivals(ServerLevel sl, long a, long b) {
		if (sl == null || a == 0L || b == 0L || a == b) {
			return false;
		}
		return rivals(label(sl, a), label(sl, b));
	}

	public static boolean rivals(String a, String b) {
		if (!named(a) || !named(b)) {
			return false;
		}
		// The ace (FV-80, user 10-25): the "-2" side (noxes2, noxes-FOX2-2, noxes-FOX3-2) hunts it and it hunts them; nothing else.
		if (ace(a) || ace(b)) {
			String other = ace(a) ? b : a;
			return !ace(other) && (two(other) || fox2Two(other) || bvrTwo(other));
		}
		boolean hit;
		if (fox2(a) && fox2(b)) {
			hit = fox2Two(a) != fox2Two(b);
		} else if (bvr(a) && bvr(b)) {
			hit = bvrTwo(a) != bvrTwo(b);
		} else {
			hit = (one(a) && two(b)) || (two(a) && one(b))
					|| (fox2(a) && !fox2(b)) || (fox2(b) && !fox2(a))
					|| (bvr(a) && !bvr(b)) || (bvr(b) && !bvr(a));
		}
		// #region agent log
		if ((fox2(a) && fox2(b)) || (bvr(a) && bvr(b))) {
			dbg("F1", "DsNoxesSpar.rivals", hit ? "pair" : "same-variant",
					"{\"a\":\"" + esc(a) + "\",\"b\":\"" + esc(b) + "\",\"hit\":" + hit
							+ ",\"a2\":" + (fox2(a) ? fox2Two(a) : bvrTwo(a))
							+ ",\"b2\":" + (fox2(b) ? fox2Two(b) : bvrTwo(b)) + "}");
		}
		// #endregion
		return hit;
	}

	public static boolean one(String raw) {
		return named(raw) && !ace(raw) && !two(raw) && !fox2(raw) && !bvr(raw);
	}

	/** The ace aircraft (com.yourname.radaraddon.campaign.AcePilot.BLUEPRINT_NAME). */
	public static boolean ace(String raw) {
		return raw != null && raw.toLowerCase(Locale.ROOT).contains("fv-80");
	}

	public static boolean fox2(String raw) {
		if (raw == null || raw.isBlank()) {
			return false;
		}
		String s = raw.toLowerCase(Locale.ROOT);
		return named(s) && (s.contains("fox2") || s.contains("fox-2") || s.contains("fox_2"));
	}

	public static boolean bvr(String raw) {
		if (raw == null || raw.isBlank() || fox2(raw)) {
			return false;
		}
		String s = raw.toLowerCase(Locale.ROOT);
		return named(s) && (s.contains("bvr") || s.contains("fox3") || s.contains("fox-3")
				|| s.contains("fox_3"));
	}

	public static boolean aroundFox2(Level level, BlockPos pos) {
		if (!(level instanceof ServerLevel sl) || pos == null) {
			return false;
		}
		Object ship = VS2ReflectionHelper.getShipManagingPos(sl, pos);
		long id = ship == null ? 0L : VS2ReflectionHelper.getShipId(ship);
		return fox2(label(sl, id));
	}

	public static boolean aroundBvr(Level level, BlockPos pos) {
		if (!(level instanceof ServerLevel sl) || pos == null) {
			return false;
		}
		Object ship = VS2ReflectionHelper.getShipManagingPos(sl, pos);
		long id = ship == null ? 0L : VS2ReflectionHelper.getShipId(ship);
		return bvr(label(sl, id));
	}

	public static boolean two(String raw) {
		if (raw == null || raw.isBlank() || fox2(raw) || bvr(raw)) {
			return false;
		}
		String s = raw.toLowerCase(Locale.ROOT);
		return s.contains("noxes2") || s.contains("noxes_2") || s.contains("noxes-2");
	}

	public static boolean fox2Two(String raw) {
		return fox2(raw) && pairSuffix(raw);
	}

	public static boolean bvrTwo(String raw) {
		return bvr(raw) && pairSuffix(raw);
	}

	private static boolean pairSuffix(String raw) {
		if (raw == null || raw.isBlank()) {
			return false;
		}
		String s = raw.toLowerCase(Locale.ROOT);
		return s.endsWith("-2") || s.endsWith("_2") || s.contains("fox2-2") || s.contains("fox3-2")
				|| s.contains("fox-2-2") || s.contains("fox-3-2");
	}

	public static boolean named(String raw) {
		if (raw == null || raw.isBlank()) {
			return false;
		}
		return raw.toLowerCase(Locale.ROOT).contains("noxes") || ace(raw);
	}

	public static String label(ServerLevel sl, long shipId) {
		if (sl == null || shipId == 0L) {
			return "";
		}
		long now = sl.getGameTime();
		String cached = LABEL.get(shipId);
		Long at = LABEL_AT.get(shipId);
		if (cached != null && !cached.isBlank() && at != null && now - at < 200L) {
			return cached;
		}
		if (cached != null && cached.isBlank() && at != null && now - at < 40L) {
			return cached;
		}
		String found = readLabel(sl, shipId);
		LABEL.put(shipId, found);
		LABEL_AT.put(shipId, now);
		return found;
	}

	private static String readLabel(ServerLevel sl, long shipId) {
		// A TAOV AI hull: the blueprint TAOV put on it now wins over names saved by ship id, which outlive it (TAOV pools hulls and
		// reuses ids for other blueprints; user 10-25: noxes on old FV-80 hulls were taken for the ace).
		// Campaign hulls keep the old reading (their AI_INFO name is the campaign template's).
		String live = com.yourname.radaraddon.campaign.CampaignBodies.member(sl, shipId) ? ""
				: com.yourname.radaraddon.ai.AiInfoName.of(VS2ReflectionHelper.getLoadedShipById(sl, shipId));
		if (!live.isEmpty()) {
			return live;
		}
		String host = DsPolicyStore.hostName(shipId);
		if (named(host)) {
			// #region agent log
			if (fox2(host) || bvr(host)) {
				dbg("F3", "DsNoxesSpar.readLabel", "host",
						"{\"src\":\"host\",\"name\":\"" + esc(host) + "\",\"id\":" + shipId
								+ ",\"two\":" + (fox2(host) ? fox2Two(host) : bvrTwo(host)) + "}");
			}
			// #endregion
			return host;
		}
		String slug = DsPolicyStore.hostSlug(shipId);
		if (named(slug)) {
			return slug;
		}
		Object ship = VS2ReflectionHelper.getLoadedShipById(sl, shipId);
		if (ship == null) {
			ship = VS2ReflectionHelper.getShipById(sl, shipId);
		}
		String vs = VS2ReflectionHelper.getShipSlug(ship);
		if (named(vs)) {
			return vs;
		}
		String fromBe = schematicName(sl, ship);
		if (named(fromBe)) {
			DsPolicyStore.rememberSchematic(shipId, "default", ace(fromBe) ? "FV-80" :
					bvr(fromBe) ? (bvrTwo(fromBe) ? "noxes-FOX3-2" : "noxes-FOX3")
							: (fox2(fromBe) ? (fox2Two(fromBe) ? "noxes-FOX2-2" : "noxes-FOX2")
									: (two(fromBe) ? "noxes2" : "noxes")));
			// #region agent log
			if (fox2(fromBe) || bvr(fromBe)) {
				dbg("F3", "DsNoxesSpar.readLabel", "schematic",
						"{\"src\":\"be\",\"name\":\"" + esc(fromBe) + "\",\"id\":" + shipId
								+ ",\"two\":" + (fox2(fromBe) ? fox2Two(fromBe) : bvrTwo(fromBe)) + "}");
			}
			// #endregion
			return fromBe;
		}
		if (named(host)) {
			return host;
		}
		return vs == null ? "" : vs;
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
			return "";
		}
		try {
			return namedIn(be.saveWithoutMetadata(), 0);
		} catch (Throwable ignored) {
			return named(path) ? path : "";
		}
	}

	private static String namedIn(Tag tag, int depth) {
		if (tag == null || depth > 5) {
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
				if (named(key)) {
					return key;
				}
				String inner = namedIn(c.get(key), depth + 1);
				if (!inner.isEmpty()) {
					return inner;
				}
			}
			return "";
		}
		if (type == Tag.TAG_LIST) {
			ListTag list = (ListTag) tag;
			int n = Math.min(list.size(), 24);
			for (int i = 0; i < n; i++) {
				String inner = namedIn(list.get(i), depth + 1);
				if (!inner.isEmpty()) {
					return inner;
				}
			}
		}
		return "";
	}

	public static void dbgPick(ServerLevel sl, long myId, long id, boolean rival, String why) {
		// #region agent log
		String a = label(sl, myId);
		String b = label(sl, id);
		if ((fox2(a) && fox2(b)) || (bvr(a) && bvr(b))) {
			dbg("F4", "DsNoxesSpar.dbgPick", why,
					"{\"a\":\"" + esc(a) + "\",\"b\":\"" + esc(b) + "\",\"rival\":" + rival + "}");
		}
		// #endregion
	}

	private static void dbg(String hypothesisId, String location, String message, String dataJson) {
		long now = System.currentTimeMillis();
		if (now - LAST_SPAR_LOG <= 2000L) {
			return;
		}
		LAST_SPAR_LOG = now;
		try {
			String line = "{\"sessionId\":\"a1aecd\",\"hypothesisId\":\"" + hypothesisId
					+ "\",\"location\":\"" + location + "\",\"message\":\"" + message
					+ "\",\"data\":" + dataJson + ",\"timestamp\":" + now
					+ ",\"runId\":\"fox-pair\"}\n";
			if (com.yourname.radaraddon.debug.DebugProbe.ON) java.nio.file.Files.write(java.nio.file.Path.of("D:/5/debug-a1aecd.log"),
					line.getBytes(java.nio.charset.StandardCharsets.UTF_8),
					java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
		} catch (Throwable ignored) {
		}
	}

	private static String esc(String raw) {
		return raw == null ? "" : raw.replace("\\", "/").replace("\"", "'");
	}
}
