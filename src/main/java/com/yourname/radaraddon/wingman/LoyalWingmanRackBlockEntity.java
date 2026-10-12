package com.yourname.radaraddon.wingman;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public class LoyalWingmanRackBlockEntity extends BlockEntity {

	private int cooldown;

	public LoyalWingmanRackBlockEntity(BlockPos pos, BlockState state) {
		super(RadarAddonMod.LOYAL_WINGMAN_RACK_BE.get(), pos, state);
	}

	public void serverTick() {
		if (cooldown > 0) cooldown--;
		if (level instanceof ServerLevel sl && VS2ReflectionHelper.isLiveMinecraftLevel(sl)
				&& (sl.getGameTime() & 15L) == (worldPosition.asLong() & 15L)) {
			WingmanRackIndex.noteRack(sl, worldPosition);
		}
	}

	@Override
	public void setRemoved() {
		if (level instanceof ServerLevel sl) {
			WingmanRackIndex.forgetRack(sl, worldPosition);
		}
		super.setRemoved();
	}

	public boolean tryConsumePulse() {
		if (cooldown > 0) return false;
		cooldown = 40;
		return true;
	}
}
