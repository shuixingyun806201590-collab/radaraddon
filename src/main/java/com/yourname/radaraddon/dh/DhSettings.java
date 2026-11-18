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
	/** The entries this mod has set a value of its own on, and those DH does not let another mod set: those are not touched at all. */
	private final java.util.Set<String> ours = new java.util.LinkedHashSet<>(), notAllowed = new java.util.LinkedHashSet<>();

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

	/** The user's own value as a number (DH keeps some as text). */
	public double ownNumber(String key, double or) {
		Object v = own(key);
		if (v instanceof Number n) return n.doubleValue();
		try {
			return v == null ? or : Double.parseDouble(v.toString().trim());
		} catch (NumberFormatException e) {
			return or;
		}
	}

	/**
	 * Sets the value "by another mod", kept within the entry's own bounds; null takes it back, and the user's own value
	 * is in force again. That is the only way a value is ever set here: DH keeps such a value beside the user's and never
	 * writes it to its file. An entry DH does not let another mod set is not touched at all (the one other way, setting
	 * the user's value in memory, would end up in DH's file the next time DH saves it for whatever reason). False: the
	 * entry is not there, DH does not allow it, or DH refused.
	 */
	public boolean set(String key, Object value) {
		Object entry = entries.get(key);
		if (entry == null) return false;
		try {
			Class<?> c = entry.getClass();
			if (!Boolean.TRUE.equals(c.getMethod("getAllowApiOverride").invoke(entry))) {
				notAllowed.add(key);
				return false;
			}
			if (value instanceof Number n) {
				Object min = c.getMethod("getMin").invoke(entry), max = c.getMethod("getMax").invoke(entry), now = c.getMethod("getDefaultValue").invoke(entry);
				double v = n.doubleValue();
				if (min instanceof Number lo) v = Math.max(v, lo.doubleValue());
				if (max instanceof Number hi) v = Math.min(v, hi.doubleValue());
				value = now instanceof Double ? (Object) v : now instanceof Float ? (Object) (float) v : now instanceof Long ? (Object) (long) v : now instanceof String ? (Object) Double.toString(v) : (Object) (int) Math.round(v);
			}
			Method m = find(c, "setApiValue");
			if (m == null) return false;
			m.invoke(entry, value);
			if (value == null) ours.remove(key);
			else ours.add(key);
			return true;
		} catch (ReflectiveOperationException | RuntimeException e) {
			return false;
		}
	}

	/** Every value this mod has set is taken back: DH is as the user has it. */
	public void release() {
		for (String key : new java.util.ArrayList<>(ours)) set(key, null);
	}

	/** Which entries carry a value of this mod's now, and which DH does not let another mod set. */
	public String how() {
		return "set as another mod's value (DH's file is not written): " + (ours.isEmpty() ? "none" : String.join(", ", ours))
				+ (notAllowed.isEmpty() ? "" : "; left alone because DH does not let another mod set them: " + String.join(", ", notAllowed));
	}

	private static Method find(Class<?> c, String name) {
		for (Method m : c.getMethods()) if (m.getName().equals(name) && m.getParameterCount() == 1) return m;
		return null;
	}
}
