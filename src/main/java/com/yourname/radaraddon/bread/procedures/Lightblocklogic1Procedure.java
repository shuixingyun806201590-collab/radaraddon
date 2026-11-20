package com.yourname.radaraddon.bread.procedures;

import com.yourname.radaraddon.bread.block.BreadHmgGun;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

/**
 * Button handler for the muzzle-flash flag. The original label procedure also toggled this flag
 * on every redraw; this one only toggles when the button asks, and the screen reads the flag itself.
 */
public final class Lightblocklogic1Procedure {
	private Lightblocklogic1Procedure() {}

	public static void toggle(Level level, BlockPos pos) {
		if (level.getBlockEntity(pos) instanceof BreadHmgGun gun) {
			gun.setFiringFlash(!gun.firingFlash());
			level.sendBlockUpdated(pos, level.getBlockState(pos), level.getBlockState(pos), 3);
		}
	}
}
