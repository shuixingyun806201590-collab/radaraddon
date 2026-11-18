package com.yourname.radaraddon.dh;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * PL-024 A: Distant Horizons' own settings, reached without this mod being built against DH (DH is not a dependency).
 * DH's public API has its client settings only; the server's limits are entries of DH's internal config, found here by
 * name (read off DH 2.4.5). Each entry can hold a value "set by another mod" beside the user's own: that is what is set,
 * so DH's config file stays as the user wrote it. An entry that is not there in the DH that is installed is left out and
 * named in {@link #missing}; nothing is guessed.
 */
public final class DhSettings {
	public static final String REQUESTS = "Server.generationRequestRateLimit", DISTANCE = "Server.maxGenerationRequestDistance", PLAYER_KB = "Server.playerBandwidthLimit",
			GLOBAL_KB = "Server.globalBandwidthLimit", ADAPTIVE = "Server.enableAdaptiveTransferSpeed", THREADS = "Common$MultiThreading.numberOfThreads",
			RUN_RATIO = "Common$MultiThreading.threadRunTimeRatio";
	private static final String[] ALL = {REQUESTS, DISTANCE, PLAYER_KB, GLOBAL_KB, ADAPTIVE, THREADS, RUN_RATIO};
	private final Map<String, Object> entries = new LinkedHashMap<>();
	public String missing = "";

	private DhSettings() {
	}

	/** DH's entries as far as they are there; null: DH's config is not to be found at all. */
	public static DhSettings find() {
		DhSettings s = new DhSettings();
		ClassLoader loader = DhSettings.class.getClassLoader();
		for (String key : ALL) {
			int dot = key.lastIndexOf('.');
			try {
				Class<?> c = Class.forName("com.seibel.distanthorizons.core.config.Config$" + key.substring(0, dot), true, loader);
				Field f = c.getField(key.substring(dot + 1));
				Object entry = f.get(null);
				if (entry == null) throw new NoSuchFieldException(key);
				entry.getClass().getMethod("get");
				s.entries.put(key, entry);
			} catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
				s.missing += (s.missing.isEmpty() ? "" : ", ") + key;
			}
		}
		return s.entries.isEmpty() ? null : s;
	}

	public boolean has(String key) {
		return entries.containsKey(key);
	}

	/** The value in force (another mod's if one is set, else the user's); null if the entry is not there. */
	public Object get(String key) {
		return call(key, "get");
	}

	/** The user's own value, whatever another mod has set. */
	public Object own(String key) {
		Object v = call(key, "getTrueValue");
		return v != null ? v : get(key);
	}

	private Object call(String key, String method) {
		Object entry = entries.get(key);
		if (entry == null) return null;
		try {
			return entry.getClass().getMethod(method).invoke(entry);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return null;
		}
	}

	public int number(String key, int or) {
		Object v = get(key);
		return v instanceof Number n ? n.intValue() : or;
	}

	/**
	 * Sets the value "by another mod", kept within the entry's own bounds; null takes it back. Where DH does not let an
	 * entry be set that way, the value in memory is set without DH writing its file. False: the entry is not there, or
	 * DH refused.
	 */
	public boolean set(String key, Object value) {
		Object entry = entries.get(key);
		if (entry == null) return false;
		try {
			Class<?> c = entry.getClass();
			if (value instanceof Number n) {
				Object min = c.getMethod("getMin").invoke(entry), max = c.getMethod("getMax").invoke(entry), now = c.getMethod("getDefaultValue").invoke(entry);
				double v = n.doubleValue();
				if (min instanceof Number lo) v = Math.max(v, lo.doubleValue());
				if (max instanceof Number hi) v = Math.min(v, hi.doubleValue());
				value = now instanceof Double ? (Object) v : now instanceof Long ? (Object) (long) v : (Object) (int) Math.round(v);
			}
			boolean api = Boolean.TRUE.equals(c.getMethod("getAllowApiOverride").invoke(entry));
			Method m = find(c, api ? "setApiValue" : "setWithoutSaving");
			if (m == null || (!api && value == null)) return false;
			m.invoke(entry, value);
			return true;
		} catch (ReflectiveOperationException | RuntimeException e) {
			return false;
		}
	}

	private static Method find(Class<?> c, String name) {
		for (Method m : c.getMethods()) if (m.getName().equals(name) && m.getParameterCount() == 1) return m;
		return null;
	}
}
