package com.yourname.radaraddon.deadlystrike;

import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.fml.ModList;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 把命名编制写进世界 datapack，并热追加进 TAOV 生成表。不改 TAOV 源码。
 */
public final class DsTaovPoolInsert {

	private static final String LOADER = "com.verr1.taov.blocks.ai_spawner.AIVehicleUnitLoader";
	private static final String UNIT = "com.verr1.taov.blocks.ai_spawner.AIVehicleUnit";
	private static final String CATEGORY = "radaraddon:custom";

	private DsTaovPoolInsert() {
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	public static void collectCustom(List<DsLibraryEntry> rows) {
		if (rows == null || !ModList.get().isLoaded("taov_core")) {
			return;
		}
		try {
			Class<?> loaderClz = Class.forName(LOADER);
			Object instance = loaderClz.getField("INSTANCE").get(null);
			Method view = loaderClz.getMethod("view");
			Map raw = (Map) view.invoke(instance);
			if (raw == null) {
				return;
			}
			for (Object bucket : raw.values()) {
				if (!(bucket instanceof List list)) {
					continue;
				}
				for (Object unit : list) {
					if (unit == null) {
						continue;
					}
					String ns = String.valueOf(read(unit, "namespace"));
					if (ns == null || ns.isBlank() || "minecraft".equals(ns) || "null".equals(ns)) {
						continue;
					}
					String name = String.valueOf(read(unit, "name"));
					if (name == null || name.isBlank() || "null".equals(name)) {
						continue;
					}
					boolean exists = false;
					for (DsLibraryEntry e : rows) {
						if (e != null && name.equals(e.name) && e.source == DsLibraryEntry.SRC_TAOV) {
							exists = true;
							break;
						}
					}
					if (exists) {
						continue;
					}
					DsLibraryEntry e = new DsLibraryEntry();
					e.name = name;
					e.source = DsLibraryEntry.SRC_TAOV;
					e.air = true;
					String vehicle = String.valueOf(read(unit, "vehicleType"));
					String profession = String.valueOf(read(unit, "profession"));
					if (vehicle != null && vehicle.toLowerCase(Locale.ROOT).contains("ship")) {
						e.air = false;
					}
					String blob = (name + " " + vehicle + " " + profession).toLowerCase(Locale.ROOT);
					e.bomber = blob.contains("bomber") || blob.contains("ye28") || blob.contains("il28")
							|| blob.contains("il-28") || blob.contains("轰炸");
					e.note = ns;
					e.time = 0L;
					rows.add(e);
				}
			}
		} catch (Throwable ignored) {
		}
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	public static String nsOf(String unitName) {
		if (unitName == null || unitName.isBlank() || !ModList.get().isLoaded("taov_core")) {
			return "";
		}
		String needle = unitName.trim();
		try {
			Class<?> loaderClz = Class.forName(LOADER);
			Object instance = loaderClz.getField("INSTANCE").get(null);
			Method view = loaderClz.getMethod("view");
			Map raw = (Map) view.invoke(instance);
			if (raw == null) {
				return "";
			}
			for (Object bucket : raw.values()) {
				if (!(bucket instanceof List list)) {
					continue;
				}
				for (Object unit : list) {
					if (unit == null) {
						continue;
					}
					String name = String.valueOf(read(unit, "name"));
					if (needle.equals(name)) {
						String ns = String.valueOf(read(unit, "namespace"));
						return ns == null || "null".equals(ns) ? "" : ns;
					}
				}
			}
		} catch (Throwable ignored) {
		}
		return "";
	}

	public static String register(ServerLevel level, String name, boolean air) {
		if (level == null || name == null || name.isBlank()) {
			return "名称无效";
		}
		if (!ModList.get().isLoaded("taov_core")) {
			return "本机未装 TAOV，无法登记生成池。仍可用库里「生成此编制」后备。";
		}
		try {
			writeDatapack(level, name, air);
		} catch (Exception e) {
			return "写 datapack 失败：" + e.getClass().getSimpleName();
		}
		String hot = hotAppend(name, air);
		if (hot != null) {
			return "已写 datapack，但热插入失败（" + hot + "）。重载/重启后 /cai spawn radaraddon " + name;
		}
		return null;
	}

	private static void writeDatapack(ServerLevel level, String name, boolean air) throws Exception {
		Path root = level.getServer().getWorldPath(net.minecraft.world.level.storage.LevelResource.DATAPACK_DIR)
				.resolve("radaraddon_ai");
		Files.createDirectories(root.resolve("data").resolve("radaraddon").resolve("ai_vehicles"));
		Path mcmeta = root.resolve("pack.mcmeta");
		if (!Files.exists(mcmeta)) {
			Files.writeString(mcmeta, "{\"pack\":{\"pack_format\":15,\"description\":\"radaraddon AI pool\"}}",
					StandardCharsets.UTF_8);
		}
		Path json = root.resolve("data").resolve("radaraddon").resolve("ai_vehicles").resolve("custom.json");
		List<String> names = new ArrayList<>();
		if (Files.exists(json)) {
			String prev = Files.readString(json, StandardCharsets.UTF_8);
			int idx = 0;
			while (true) {
				int a = prev.indexOf("\"name\":", idx);
				if (a < 0) {
					break;
				}
				int q1 = prev.indexOf('"', a + 7);
				int q2 = q1 < 0 ? -1 : prev.indexOf('"', q1 + 1);
				if (q2 < 0) {
					break;
				}
				names.add(prev.substring(q1 + 1, q2));
				idx = q2 + 1;
			}
		}
		if (!names.contains(name)) {
			names.add(name);
		}
		StringBuilder sb = new StringBuilder();
		sb.append("[\n");
		for (int i = 0; i < names.size(); i++) {
			if (i > 0) {
				sb.append(",\n");
			}
			sb.append("  {\"namespace\":\"radaraddon\",\"name\":\"").append(escape(names.get(i)))
					.append("\",\"vehicleType\":\"")
					.append(air ? "taov_core:default" : "taov_core:ship")
					.append("\",\"strengthReference\":30,\"profession\":\"taov_core:default\",\"weight\":1,")
					.append("\"generateDistance\":150}");
		}
		sb.append("\n]\n");
		Files.writeString(json, sb.toString(), StandardCharsets.UTF_8);
	}

	private static String escape(String s) {
		return s.replace("\\", "").replace("\"", "");
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static String hotAppend(String name, boolean air) {
		try {
			Class<?> loaderClz = Class.forName(LOADER);
			Object instance = loaderClz.getField("INSTANCE").get(null);
			Method view = loaderClz.getMethod("view");
			Map raw = (Map) view.invoke(instance);
			Map<String, List<?>> copy = new LinkedHashMap<>();
			if (raw != null) {
				for (Object k : raw.keySet()) {
					Object v = raw.get(k);
					List list = new ArrayList<>();
					if (v instanceof List src) {
						list.addAll(src);
					}
					copy.put(String.valueOf(k), list);
				}
			}
			List bucket = new ArrayList<>();
			if (copy.containsKey(CATEGORY)) {
				bucket.addAll(copy.get(CATEGORY));
			}
			Object unit = makeUnit(name, air);
			if (unit == null) {
				return "构造单位失败";
			}
			boolean exists = false;
			for (Object o : bucket) {
				if (o != null && name.equals(String.valueOf(read(o, "name")))) {
					exists = true;
					break;
				}
			}
			if (!exists) {
				bucket.add(unit);
			}
			copy.put(CATEGORY, Collections.unmodifiableList(bucket));
			Map frozen = Collections.unmodifiableMap(copy);
			Field f = loaderClz.getDeclaredField("offersByCategory");
			f.setAccessible(true);
			f.set(instance, frozen);
			return null;
		} catch (Throwable t) {
			return t.getClass().getSimpleName();
		}
	}

	private static Object makeUnit(String name, boolean air) {
		try {
			Class<?> clz = Class.forName(UNIT);
			Constructor<?> ctor = clz.getConstructor(String.class, String.class, String.class, int.class,
					String.class, int.class, int.class);
			return ctor.newInstance("radaraddon", name, air ? "taov_core:default" : "taov_core:ship",
					30, "taov_core:default", 1, 150);
		} catch (Throwable t) {
			return null;
		}
	}

	private static Object read(Object o, String field) {
		try {
			Field f = o.getClass().getField(field);
			return f.get(o);
		} catch (Throwable t) {
			return null;
		}
	}
}
