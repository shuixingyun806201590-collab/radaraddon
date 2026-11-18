package com.yourname.radaraddon.ctab;

/**
 * CTAB-1: sub-categories inside the single radaraddon creative tab.
 * Pure Java (no Minecraft types) so the offline test can load it; only the client uses it.
 * Row order in the picker = declaration order.
 */
public enum CreativeSubTab {
	ALL,
	SENSORS,
	MISSILES,
	LAUNCHERS,
	GUNS,
	VEHICLES,
	SHIPYARD,
	ARMOR,
	INFANTRY,
	DECOR,
	OTHER;

	/** Language key, e.g. {@code ctab.radaraddon.armor}. */
	public String langKey() {
		return "ctab.radaraddon." + name().toLowerCase(java.util.Locale.ROOT);
	}
}
