package com.yourname.radaraddon.tankgun;

import net.minecraft.resources.ResourceLocation;
import rbasamoyai.createbigcannons.cannons.big_cannons.material.BigCannonMaterial;
import rbasamoyai.createbigcannons.cannons.big_cannons.material.BigCannonMaterialProperties;

/**
 * TKG-1 CBC material {@code radaraddon:tank_gun} (card docs/ai/tasks/2026-11-24-tkg1-tank-gun-first-round.md 3.1),
 * written after {@code grapple/GrappleMaterial}: its own material, so CBC itself refuses to join a tank gun part to a
 * steel / cast iron / bronze part (CBC compares material objects). First touched from the block registration supplier,
 * never from the mod constructor (CBC's material table is a plain HashMap its own static init also writes).
 * <ul>
 * <li>minimumVelocityPerBarrel 0: a round with no powder never sticks in the bore;</li>
 * <li>maxSafePropellantStress 1: the unitary round adds no stress; a CBC powder charge or cartridge rammed in by hand
 * overloads it and CBC bursts the gun by its own rules (expected, card 3.1);</li>
 * <li>minimumSpread 0.01, no spread reduction per barrel: the round brings no propellant, so no spread to reduce.</li>
 * </ul>
 * Top-level class.
 */
public final class TankGunMaterial {
	private TankGunMaterial() {}

	public static final ResourceLocation ID = new ResourceLocation("radaraddon", "tank_gun");
	private static volatile BigCannonMaterial material;

	public static synchronized BigCannonMaterial get() {
		BigCannonMaterial m = material;
		if (m != null) return m;
		m = BigCannonMaterial.fromNameOrNull(ID);
		if (m == null) {
			m = BigCannonMaterial.register(ID, BigCannonMaterialProperties.builder()
					.minimumVelocityPerBarrel(0.0)
					.weight(4.0F)
					.maxSafePropellantStress(1)
					.failureMode(BigCannonMaterialProperties.FailureMode.FRAGMENT)
					.connectsInSurvival(true)
					.isWeldable(false)
					.weldDamage(0)
					.weldStressPenalty(0)
					.minimumSpread(0.01F)
					.spreadReductionPerBarrel(0.0F)
					.build());
		}
		material = m;
		return m;
	}

	public static boolean is(BigCannonMaterial m) {
		return m != null && ID.equals(m.name());
	}
}
