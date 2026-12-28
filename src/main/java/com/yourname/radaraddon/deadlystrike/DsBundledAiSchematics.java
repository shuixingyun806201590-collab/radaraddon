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
			"default-ch53.nbt",
			"default-ch53-2.nbt",
			"default-FV-80.nbt",
			"default-il-28AGM.nbt",
			"default-il-28ARM.nbt",
			"default-il-28bomb.nbt",
			"default-il-28jdam.nbt",
			"default-il-28mine.nbt",
			"default-il-28torpedo.nbt",
			"default-krwqm.nbt",
			"default-noxes-FOX2-2.nbt",
			"default-noxes-FOX2.nbt",
			"default-noxes-FOX3-2.nbt",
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
		Class<?> keyClz;
		try {
			keyClz = Class.forName("com.verr1.taov.unstable.data.schematic.SchematicKey");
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
            // Preserve legacy keys and per-sortie AI_INFO. Decode a fresh copy of one fuselage.
            if (root != null && file.startsWith("default-rseji")) {
                CompoundTag base = readBundled("default-rseji.nbt");
                if (base != null) {
                    CompoundTag body = base.getCompound("schematicsContent");
                    CompoundTag palette = body.getCompound("offset_palette");
                    for (String id : palette.getAllKeys()) {
                        CompoundTag slot = palette.getCompound(id);
                        if (!"radaraddon:agm_missile_4rack".equals(slot.getString("Name"))) continue;
                        slot.putString("Name","radaraddon:weapon_hardpoint_placeholder");
                        slot.getCompound("Properties").putString("type","primary");
                        slot.getCompound("Properties").putString("mount","up");
                        CompoundTag blocks = body.getCompound("block_data");
                        for (String k : blocks.getAllKeys()) {
                            CompoundTag b = blocks.getCompound(k);
                            if (id.equals(Integer.toString(b.getInt("paletteId")))) b.putInt("extraDataId",-1);
                        }
                    }
                    root.put("schematicsContent",body);
                }
            }
			if (root == null || !root.contains("schematicsKey", 10) || !root.contains("schematicsContent", 10)) {
				RadarAddonMod.LOGGER.warn("[radaraddon] bundled AI schematic missing: {}", file);
				continue;
			}
			try {
				Object key = keyDecode.invoke(null, root.getCompound("schematicsKey"));
				if (key == null) {
					continue;
				}
				boolean pair = file.contains("FOX2-2") || file.contains("FOX3-2");
				if (pair) {
					String want = file.contains("FOX3-2") ? "noxes-FOX3-2" : "noxes-FOX2-2";
					key = keyClz.getConstructor(String.class, String.class).newInstance("default", want);
				}
				// A file whose inner key differs from its name (default-rseji-AGM.nbt is keyed default:rsAGM) is also put under the
				// name: the pool row and the campaign helicopter ask for default:rseji-AGM, and TAOV spawning a row with no schematic
				// leaves a one-block hull flying at full thrust (10-24, TPS 1). The inner key stays as it was.
				Object named = fileKey(keyClz, file);
				if (!pair && named != null && !named.equals(key) && loaded.get(named) == null) {
					Object alias = bodyDecode.invoke(null, root.getCompound("schematicsContent"));
					if (alias != null) {
						loaded.put(named, alias);
						added++;
					}
				}
				Object existing = loaded.get(key);
				if (existing != null && !pair) {
					skip++;
					// #region agent log
					dbgInject(file, true, key, existing);
					// #endregion
					continue;
				}
				Object body = bodyDecode.invoke(null, root.getCompound("schematicsContent"));
				if (body == null) {
					continue;
				}
				loaded.put(key, body);
				added++;
				// #region agent log
				dbgInject(file, false, key, existing);
				// #endregion
			} catch (Throwable t) {
				RadarAddonMod.LOGGER.warn("[radaraddon] bundled AI schematic fail {}: {}", file, t.toString());
			}
		}
		if (added > 0 || skip > 0) {
			RadarAddonMod.LOGGER.info("[radaraddon] bundled AI schematics added={} skipExisting={}", added, skip);
		}
	}

	/** The key the file name spells, {@code <namespace>-<name>.nbt} (namespaces have no '-'); null if it does not parse. */
	private static Object fileKey(Class<?> keyClz, String file) {
		String base = file.substring(0, file.length() - 4);
		int dash = base.indexOf('-');
		if (dash <= 0 || dash == base.length() - 1) {
			return null;
		}
		try {
			return keyClz.getConstructor(String.class, String.class).newInstance(base.substring(0, dash), base.substring(dash + 1));
		} catch (Throwable t) {
			return null;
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

	private static void dbgInject(String file, boolean skipped, Object key, Object existing) {
		if (file == null || (!file.contains("FOX2-2") && !file.contains("FOX3-2"))) {
			return;
		}
		// #region agent log
		try {
			String kn = "";
			if (key != null) {
				java.lang.reflect.Field nf = key.getClass().getDeclaredField("name");
				nf.setAccessible(true);
				Object v = nf.get(key);
				kn = v == null ? "" : v.toString();
			}
			long now = System.currentTimeMillis();
			String line = "{\"sessionId\":\"a1aecd\",\"hypothesisId\":\"F2\",\"location\":\"DsBundledAiSchematics.inject\",\"message\":\""
					+ (skipped ? "skip" : "added") + "\",\"data\":{\"file\":\"" + file
					+ "\",\"skip\":" + skipped + ",\"key\":\"" + kn.replace("\"", "'")
					+ "\",\"had\":" + (existing != null) + "},\"timestamp\":" + now
					+ ",\"runId\":\"fox-pair-2\"}\n";
			if (com.yourname.radaraddon.debug.DebugProbe.ON) java.nio.file.Files.write(java.nio.file.Path.of("D:/5/debug-a1aecd.log"),
					line.getBytes(java.nio.charset.StandardCharsets.UTF_8),
					java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
		} catch (Throwable ignored) {
		}
		// #endregion
	}
}
