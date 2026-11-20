package com.yourname.radaraddon.bread.procedures;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.ItemStack;

/** Slot 0 must be in {@code radaraddon:machinegun_ammo}. Same check as the original procedure. */
public final class MachinegunlogicProcedure {
	private MachinegunlogicProcedure() {}

	public static boolean execute(ItemStack stack, int slot) {
		return slot == 0 && stack != null && !stack.isEmpty()
				&& stack.is(ItemTags.create(new ResourceLocation("radaraddon", "machinegun_ammo")));
	}
}
