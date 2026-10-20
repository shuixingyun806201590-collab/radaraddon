package com.yourname.radaraddon.deadlystrike;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** World library index. A full library refuses a new name and does not report success. */
public final class DsLibraryCatalog {

	public static final int MAX = 64;

	public final Map<String, Object> programs = new LinkedHashMap<>();
	public String airDefault = "";
	public String bomberDefault = "";
	public String surfaceDefault = "";

	public boolean put(String name, Object value) {
		if (name == null || name.isBlank() || value == null) {
			return false;
		}
		if (!programs.containsKey(name) && programs.size() >= MAX) {
			return false;
		}
		programs.put(name, value);
		return true;
	}

	public Object get(String name) {
		if (name == null || name.isBlank()) {
			return null;
		}
		return programs.get(name);
	}

	public List<Object> values() {
		return new ArrayList<>(programs.values());
	}

	/** Delete clears a default that pointed at this name. */
	public boolean remove(String name) {
		if (name == null || programs.remove(name) == null) {
			return false;
		}
		if (name.equals(airDefault)) {
			airDefault = "";
		}
		if (name.equals(bomberDefault)) {
			bomberDefault = "";
		}
		if (name.equals(surfaceDefault)) {
			surfaceDefault = "";
		}
		return true;
	}

	/** Rename keeps the default pointed at the same program under the new name. */
	public boolean rename(String from, String to) {
		if (from == null || to == null || from.isBlank() || to.isBlank()) {
			return false;
		}
		if (!programs.containsKey(from)) {
			return false;
		}
		if (!from.equals(to) && programs.containsKey(to)) {
			return false;
		}
		Object value = programs.remove(from);
		programs.put(to, value);
		airDefault = retarget(airDefault, from, to);
		bomberDefault = retarget(bomberDefault, from, to);
		surfaceDefault = retarget(surfaceDefault, from, to);
		return true;
	}

	public static String retarget(String current, String from, String to) {
		if (from != null && from.equals(current)) {
			return to == null ? "" : to;
		}
		return current == null ? "" : current;
	}
}
