package com.yourname.radaraddon.grapple;

import net.minecraft.resources.ResourceLocation;
import rbasamoyai.createbigcannons.cannons.big_cannons.material.BigCannonMaterial;
import rbasamoyai.createbigcannons.cannons.big_cannons.material.BigCannonMaterialProperties;

/**
 * GRP-1 CBC material {@code radaraddon:grapple} (card 3.2): its own material, so CBC itself refuses to join a grapple
 * barrel to any other cannon (it compares material objects) - no join mixin. First touched from the block registration
 * supplier on both sides, never from the mod constructor: CBC's material table is a plain HashMap its own static init
 * also writes (review r1 item 21); {@code fromName} throws on an unknown name, the client resolves it when syncing.
 * minimumVelocityPerBarrel 0: a hook with no powder never sticks in the bore. Top-level class.
 */
public final class GrappleMaterial {
	private GrappleMaterial() {}

	public static final ResourceLocation ID = new ResourceLocation("radaraddon", "grapple");
	private static volatile BigCannonMaterial material;

	public static synchronized BigCannonMaterial get() {
		BigCannonMaterial m = material;
		if (m != null) return m;
		m = BigCannonMaterial.fromNameOrNull(ID);
		if (m == null) {
			m = BigCannonMaterial.register(ID, BigCannonMaterialProperties.builder()
					.minimumVelocityPerBarrel(0.0)
					.weight(2.0F)
					.maxSafePropellantStress(4)
					.failureMode(BigCannonMaterialProperties.FailureMode.RUPTURE)
					.connectsInSurvival(true)
					.isWeldable(false)
					.weldDamage(0)
					.weldStressPenalty(0)
					.minimumSpread(0.05F)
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
