package com.yourname.radaraddon.bread.cannon;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Marker for launchers that assemble onto CBC {@code cannon_mount} and fire AA missiles.
 */
public interface MountableAaLauncher {
	Direction getFacing(BlockState state);

	/** When true, adjacent left/right AA wing blocks are pulled into the assembly. */
	default boolean collectWings() {
		return false;
	}
}
