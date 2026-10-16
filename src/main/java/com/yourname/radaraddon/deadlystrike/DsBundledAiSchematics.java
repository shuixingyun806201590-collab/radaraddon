package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 把 jar 内置 CAI 蓝图注入 TAOV {@code AIServerSchematics}。
 * 文件夹里已有同名则不覆盖。顶层类。
 * 清单是 jar 内 {@code data/radaraddon/ai_schematics/index.txt}（由 tools/ai/jar_ai_blueprint.py 维护，构建时校验）；
 * 读不到清单才退回 {@link #FILES}。
 */
public final class DsBundledAiSchematics {

	static final String DIR = "/data/radaraddon/ai_schematics/";

	/** 旧版硬编码清单，仅在 index.txt 缺失时使用。 */
	public static final String[] FILES = {
			"default-il-28AGM.nbt",
			"default-il-28bomb.nbt",
			"default-krwqm.nbt",
			"default-noxes-FOX2.nbt",
			"default-noxes-FOX3.nbt",
			"default-noxes.nbt",
			"default-noxes2.nbt",
			"default-rseji-AGM.nbt",
			"default-rseji.nbt",
			"default-xgetl.nbt"
	};

	private DsBundledAiSchematics() {
	}

	public static void inject(Object manager) {
		if (manager == null) {
			return;
		}
		Map<Object, Object> loaded = loadedMap(manager);
		if (loaded == null) {
			return;
		}
		Method keyDecode = null;
		Method bodyDecode = null;
		try {
			Class<?> keyClz = Class.forName("com.verr1.taov.unstable.data.schematic.SchematicKey");
			Class<?> bodyClz = Class.forName("com.verr1.taov.unstable.data.schematic.AISchematic");
			keyDecode = keyClz.getMethod("deserialize", CompoundTag.class);
			bodyDecode = bodyClz.getMethod("deserialize", CompoundTag.class);
		} catch (Throwable t) {
			RadarAddonMod.LOGGER.warn("[radaraddon] bundled AI schematics: TAOV classes missing ({})", t.toString());
			return;
		}
		int added = 0;
		int skip = 0;
		for (String file : files()) {
			CompoundTag root = readBundled(file);
			if (root == null || !root.contains("schematicsKey", 10) || !root.contains("schematicsContent", 10)) {
				RadarAddonMod.LOGGER.warn("[radaraddon] bundled AI schematic missing: {}", file);
				continue;
			}
			try {
				Object key = keyDecode.invoke(null, root.getCompound("schematicsKey"));
				if (key == null) {
					continue;
				}
				if (loaded.containsKey(key)) {
					skip++;
					continue;
				}
				Object body = bodyDecode.invoke(null, root.getCompound("schematicsContent"));
				if (body == null) {
					continue;
				}
				loaded.put(key, body);
				added++;
			} catch (Throwable t) {
				RadarAddonMod.LOGGER.warn("[radaraddon] bundled AI schematic fail {}: {}", file, t.toString());
			}
		}
		if (added > 0 || skip > 0) {
			RadarAddonMod.LOGGER.info("[radaraddon] bundled AI schematics added={} skipExisting={}", added, skip);
		}
	}

	/** index.txt 中的文件名；一行一个，# 开头为注释。缺清单时返回 {@link #FILES}。 */
	public static List<String> files() {
		try (InputStream in = DsBundledAiSchematics.class.getResourceAsStream(DIR + "index.txt")) {
			if (in != null) {
				return parseIndex(new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8)).lines().toList());
			}
		} catch (Throwable t) {
			RadarAddonMod.LOGGER.warn("[radaraddon] bundled AI schematic index: {}", t.toString());
		}
		return List.of(FILES);
	}

	static List<String> parseIndex(List<String> lines) {
		Set<String> out = new LinkedHashSet<>();
		for (String raw : lines) {
			String line = raw == null ? "" : raw.trim();
			if (line.startsWith("\uFEFF")) {
				line = line.substring(1).trim();
			}
			if (line.isEmpty() || line.startsWith("#")) {
				continue;
			}
			if (!validName(line)) {
				RadarAddonMod.LOGGER.warn("[radaraddon] bundled AI schematic index: bad entry {}", line);
				continue;
			}
			out.add(line);
		}
		return new ArrayList<>(out);
	}

	/** 只允许 index 指向本目录下的 .nbt，不允许路径。 */
	static boolean validName(String file) {
		return file.toLowerCase(Locale.ROOT).endsWith(".nbt") && file.length() > 4
				&& file.indexOf('/') < 0 && file.indexOf('\\') < 0 && !file.contains("..");
	}

	private static CompoundTag readBundled(String file) {
		String path = DIR + file;
		try (InputStream in = DsBundledAiSchematics.class.getResourceAsStream(path)) {
			if (in == null) {
				return null;
			}
			return NbtIo.readCompressed(in);
		} catch (Throwable t) {
			RadarAddonMod.LOGGER.warn("[radaraddon] read bundled {}: {}", file, t.toString());
			return null;
		}
	}

	@SuppressWarnings("unchecked")
	private static Map<Object, Object> loadedMap(Object manager) {
		try {
			Field f = manager.getClass().getDeclaredField("LOADED_SCHEMATICS");
			f.setAccessible(true);
			Object v = f.get(manager);
			if (v instanceof Map<?, ?> map) {
				return (Map<Object, Object>) map;
			}
		} catch (Throwable t) {
			RadarAddonMod.LOGGER.warn("[radaraddon] bundled AI schematics map: {}", t.toString());
		}
		return null;
	}
}
