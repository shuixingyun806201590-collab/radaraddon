package com.yourname.radaraddon.worldgen.zone;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * The default terrain-pack choice, before Minecraft resolves the world's data packs. This class has no game dependencies
 * so the choice can be checked independently of a running world. Existing choices win: disabled means disabled, and a
 * world using TERR-1 is not silently migrated to a different terrain algorithm.
 */
public final class TerrainPackPolicy {
	public static final String CONTINENT = "radaraddon_continent_terrain";
	public static final String LEGACY = "radaraddon_zone_terrain";
	public static final String SWITCH = "radaraddon.zoneTerrainPack";

	private final List<String> enabled;
	private final List<String> disabled;

	private TerrainPackPolicy(List<String> enabled, List<String> disabled) {
		this.enabled = List.copyOf(enabled);
		this.disabled = List.copyOf(disabled);
	}

	public List<String> enabled() { return enabled; }
	public List<String> disabled() { return disabled; }

	/**
	 * Unset / true: default to TERR-2. terr1: retain the old launcher's default preference. false: do not add a terrain pack.
	 * A launch switch does not remove a pack already selected in a save: that would change the algorithm of its new chunks.
	 * Safe mode belongs to Minecraft/Forge and is passed through without changing its selection. No caller-owned list,
	 * including DataPackConfig.DEFAULT's lists, is modified.
	 */
	public static TerrainPackPolicy select(List<String> selected, List<String> deselected, String switchValue, boolean safeMode) {
		Objects.requireNonNull(selected, "selected");
		Objects.requireNonNull(deselected, "deselected");
		if (safeMode) return new TerrainPackPolicy(selected, deselected);
		String mode = switchValue == null ? "true" : switchValue.trim().toLowerCase(Locale.ROOT);
		if (mode.isEmpty()) mode = "true";
		if (!mode.equals("true") && !mode.equals("false") && !mode.equals("terr1"))
			throw new IllegalArgumentException(SWITCH + " must be true, false or terr1 (received " + switchValue + ")");
		List<String> enabled = new ArrayList<>(selected);
		List<String> disabled = new ArrayList<>(deselected);
		if (enabled.contains(CONTINENT) && enabled.contains(LEGACY))
			throw new IllegalStateException("Both " + CONTINENT + " and " + LEGACY
					+ " are selected. Choose one terrain pack before loading this world.");
		// A saved/manual selection, including TERR-1, is authoritative. Match vanilla's enabled-list precedence if a
		// hand-edited config lists the same pack in both places; leave unrelated packs and their ordering alone.
		if (enabled.contains(CONTINENT) || enabled.contains(LEGACY)) {
			disabled.removeIf(id -> isTerrainPack(id) && enabled.contains(id));
			return new TerrainPackPolicy(enabled, disabled);
		}
		if (mode.equals("false")) return new TerrainPackPolicy(enabled, disabled);
		String preferred = mode.equals("terr1") ? LEGACY : CONTINENT;
		if (!disabled.contains(preferred)) enabled.add(preferred);
		return new TerrainPackPolicy(enabled, disabled);
	}

	private static boolean isTerrainPack(String id) {
		return CONTINENT.equals(id) || LEGACY.equals(id);
	}
}
