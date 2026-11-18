package com.yourname.radaraddon.limb.damage;

import com.yourname.radaraddon.limb.LimbBaseBlockEntity;
import net.minecraft.world.phys.Vec3;

/** LIMB-4: the nearest leg part a line meets (which leg, which part, where in world coordinates, how far along). Top-level. */
public final class LimbArmorHit {
	public final LimbBaseBlockEntity be;
	public final int part;
	public final Vec3 at;
	public final double t;

	public LimbArmorHit(LimbBaseBlockEntity be, int part, Vec3 at, double t) {
		this.be = be;
		this.part = part;
		this.at = at;
		this.t = t;
	}
}
