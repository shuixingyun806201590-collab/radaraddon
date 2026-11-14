package com.yourname.radaraddon.vehicle.wheel;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/** GT-1 识别时找到的一个部件（根格、朝向、种类；{@link GiantScan} 内部用，顶层类）。 */
final class GiantFound {
	final BlockPos root;
	final Direction facing;
	final GiantKind kind;

	GiantFound(BlockPos root, Direction facing, GiantKind kind) {
		this.root = root;
		this.facing = facing;
		this.kind = kind;
	}
}
