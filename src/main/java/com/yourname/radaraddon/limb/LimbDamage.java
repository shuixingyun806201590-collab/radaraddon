package com.yourname.radaraddon.limb;

import net.minecraft.nbt.CompoundTag;

/**
 * LIMB-4 (the art / damage session owns this file; docs/ai/tasks/2026-11-17-limb4-walker-art-damage.md): one leg's damage
 * state, kept by its {@link LimbBaseBlockEntity} (NBT {@link #NBT}, add-only). The walk control (LIMB-3) only reads
 * {@link #usable()}: an unusable leg leaves the walk (LimbWalk#legs) and the rest stop (LimbWalk#legLost). Until LIMB-4 lands:
 * never damaged, nothing saved. Top-level class.
 */
public final class LimbDamage {
	public static final String NBT = "LimbDamage";

	/** Whether the walk may use this leg (false: destroyed / disabled until repaired). */
	public boolean usable() {
		return true;
	}

	/** Writes the state into {@code tag} (nothing written: the key is left out). */
	public void write(CompoundTag tag) {
	}

	/** Reads the state from {@code tag} (empty: undamaged). */
	public void read(CompoundTag tag) {
	}
}
