package com.yourname.radaraddon.deadlystrike.v2;

/** Shared weapon identity for one ship. Host changes do not reset this. */
public final class DsWeaponStock {
	public final String weaponGroup;
	public final String source;
	public boolean present;
	public boolean aligned;
	public int ammo;
	public int cooldown;

	public DsWeaponStock(String weaponGroup, String source, boolean present, boolean aligned, int ammo, int cooldown) {
		this.weaponGroup = weaponGroup;
		this.source = source == null || source.isBlank() ? "UNLIMITED_LEGACY" : source;
		this.present = present;
		this.aligned = aligned;
		this.ammo = ammo;
		this.cooldown = Math.max(0, cooldown);
	}

	public boolean canFire() {
		return present && aligned && cooldown <= 0 && (ammo < 0 || ammo > 0);
	}
}
