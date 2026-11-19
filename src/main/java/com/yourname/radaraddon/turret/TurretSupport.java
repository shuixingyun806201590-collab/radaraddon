package com.yourname.radaraddon.turret;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.BlockGetter;

/**
 * A gun trunnion's support arm for a sight block standing beside its gun (user 11-18: the modern gun sight must not hang
 * in the air) - block state property {@code support}. The sight is looked for in the gun's layer (the cell above the
 * trunnion), one cell to the left or right of the gun, level with the breech or one cell before / behind it; "right" is
 * clockwise of the way the trunnion faces (the muzzle's way), "front" is toward the muzzle. {@link #NONE} is the default
 * (what a block saved before the property existed reads as). Top-level enum.
 */
public enum TurretSupport implements StringRepresentable {
	NONE("none", 0, 0),
	RIGHT("right", 1, 0), RIGHT_BACK("right_back", 1, -1), RIGHT_FRONT("right_front", 1, 1),
	LEFT("left", -1, 0), LEFT_BACK("left_back", -1, -1), LEFT_FRONT("left_front", -1, 1);

	private final String name;
	/** +1 right, −1 left; +1 toward the muzzle, −1 away from it. */
	private final int side, along;

	TurretSupport(String name, int side, int along) {
		this.name = name;
		this.side = side;
		this.along = along;
	}

	@Override
	public String getSerializedName() {
		return name;
	}

	/** The cell this arm holds a sight in, for a trunnion at {@code trunnion} facing {@code facing}; null for {@link #NONE}. */
	public BlockPos cell(BlockPos trunnion, Direction facing) {
		if (this == NONE) {
			return null;
		}
		Direction right = facing.getClockWise();
		return trunnion.above().relative(side > 0 ? right : right.getOpposite()).relative(facing, along);
	}

	/**
	 * Whether this arm must hold its sight from the side: a seat (block tag {@code radaraddon:turret_crew_space}) stands in
	 * the cell under the sight - whoever sits there has the body in that cell and the head in the lower half of the
	 * sight's (user 11-19), so nothing of the arm may pass through that column below the sight's upper half.
	 */
	public boolean overSeat(BlockGetter level, BlockPos trunnion, Direction facing) {
		return this != NONE && level.getBlockState(cell(trunnion, facing).below()).is(TurretRegistry.CREW_SPACE);
	}

	/**
	 * The arm a trunnion at {@code trunnion} facing {@code facing} needs: the first of the six cells (in the order of this
	 * enum: right before left, level before back before front) that holds a block of the {@code radaraddon:turret_scope_rest}
	 * tag; {@link #NONE} when none does. Only loaded cells are read.
	 */
	public static TurretSupport detect(BlockGetter level, BlockPos trunnion, Direction facing) {
		for (TurretSupport s : values()) {
			if (s != NONE && level.getBlockState(s.cell(trunnion, facing)).is(TurretRegistry.SCOPE_REST)) {
				return s;
			}
		}
		return NONE;
	}
}
