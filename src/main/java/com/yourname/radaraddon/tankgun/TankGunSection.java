package com.yourname.radaraddon.tankgun;

import net.minecraft.util.StringRepresentable;

/**
 * TKG-1 the outer forms of a tank gun barrel block (card 3.1, PL-032 9.1, M256 style): the tapering root next to the
 * breech, plain thermal-sleeve section, the fume evacuator, the muzzle section with its reference collar. Same CBC tube in all three; only the
 * model and the outline differ, so any order joins. Top-level type (block state property).
 */
public enum TankGunSection implements StringRepresentable {
	/** The thick root behind the breech end, tapering 10 -> 8 px (user 11-24: "炮管加锥度", M256 / GDLS render). */
	ROOT("root"),
	SLEEVE("sleeve"),
	EVACUATOR("evacuator"),
	MUZZLE("muzzle");

	private final String name;

	TankGunSection(String name) {
		this.name = name;
	}

	@Override
	public String getSerializedName() {
		return this.name;
	}

	public TankGunSection next() {
		return values()[(this.ordinal() + 1) % values().length];
	}
}
