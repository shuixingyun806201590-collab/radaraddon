package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;

import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;

/**
 * 把 jar 内置 CAI 蓝图注入 TAOV {@code AIServerSchematics}。
 * 文件夹里已有同名则不覆盖。顶层类。
 */
public final class DsBundledAiSchematics {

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
		for (String file : FILES) {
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

	private static CompoundTag readBundled(String file) {
		String path = "/data/radaraddon/ai_schematics/" + file;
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
