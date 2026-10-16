package com.yourname.radaraddon.deadlystrike.v2;

/** Which provider a module instance may use. Installing a module does not create a weapon. */
public final class DsWeaponBinding {
	public static final String PGM = "PGM";
	public static final String TORPEDO = "TORPEDO";
	public static final String ARM = "ARM";
	public static final String MINE = "MINE";

	public final String weaponGroup;
	public final String providerId;
	public final String source;

	public DsWeaponBinding(String weaponGroup, String providerId, String source) {
		this.weaponGroup = weaponGroup == null ? "" : weaponGroup;
		this.providerId = providerId == null ? "" : providerId;
		this.source = source == null || source.isBlank() ? "UNLIMITED_LEGACY" : source;
	}
}
