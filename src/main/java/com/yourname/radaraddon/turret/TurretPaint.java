package com.yourname.radaraddon.turret;

import javax.annotation.Nullable;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.DyeItem;
import net.minecraft.world.item.Item;

/**
 * PL-023 P2b (user 11-18: both paints kept): the paint of a gun trunnion's fixed carriage - block state property
 * {@code paint}. {@link #TAN} is the default (what a block saved before the property existed reads as). The cradle is
 * gun-steel grey under both. Top-level enum.
 */
public enum TurretPaint implements StringRepresentable {
	TAN("tan"), GREEN("green");

	private final String name;

	TurretPaint(String name) {
		this.name = name;
	}

	@Override
	public String getSerializedName() {
		return name;
	}

	/** The paint a dye gives: green dye - green; yellow or brown dye - tan; anything else - null (not a paint). */
	@Nullable
	public static TurretPaint ofDye(@Nullable Item item) {
		if (!(item instanceof DyeItem dye)) {
			return null;
		}
		DyeColor c = dye.getDyeColor();
		return c == DyeColor.GREEN ? GREEN : c == DyeColor.YELLOW || c == DyeColor.BROWN ? TAN : null;
	}
}
