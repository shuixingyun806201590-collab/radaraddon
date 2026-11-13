package com.yourname.radaraddon.vehicle.wheel;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/** GT-1 巨型诱导轮 / 悬挂根格（只为画面：没成形时自己画，成形后由主动轮整条画）。 */
public class GiantPartBlockEntity extends BlockEntity {
	public GiantPartBlockEntity(BlockPos pos, BlockState state) {
		super(RadarAddonMod.TRACK_GIANT_PART_BE.get(), pos, state);
	}

	@Override
	public AABB getRenderBoundingBox() {
		return new AABB(worldPosition).inflate(4.0);
	}
}
