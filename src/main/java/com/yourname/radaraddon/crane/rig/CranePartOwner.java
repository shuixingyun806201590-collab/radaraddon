package com.yourname.radaraddon.crane.rig;

/**
 * LIMB-1: a block entity other than the crane base that owns {@link CranePartEntity} parts (the limb base,
 * {@code limb.LimbBaseBlockEntity}). A part claims its owner from its own tick on both sides
 * ({@code CranePartEntity.claimOwner}); the crane base keeps its own check first, unchanged. Top-level type.
 */
public interface CranePartOwner {
	/** True: {@code part} is one of this owner's (bound for posing); false: not ours - the part puts itself back. */
	boolean bindPart(CranePartEntity part);

	/**
	 * LIMB-11: whether this owner's parts shove entity {@code e} as a Create contraption does (true, the default). Any
	 * thread that runs the contraption collider (both sides); keep it cheap and free of side effects.
	 */
	default boolean partsPush(net.minecraft.world.entity.Entity e) {
		return true;
	}
}
