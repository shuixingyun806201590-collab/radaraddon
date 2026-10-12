package com.yourname.radaraddon.munitions.big_cannon;

import com.simibubi.create.AllShapes;
import com.simibubi.create.foundation.utility.VoxelShaper;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.cannon.naval.NavalCannonShapes;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import rbasamoyai.createbigcannons.munitions.big_cannon.AbstractBigCannonProjectile;
import rbasamoyai.createbigcannons.munitions.big_cannon.InertProjectileBlock;

public class NavalApShotBlock extends InertProjectileBlock {

	public NavalApShotBlock(BlockBehaviour.Properties properties) {
		super(properties);
	}

	@Override
	protected VoxelShaper makeShapes() {
		return new AllShapes.Builder(NavalCannonShapes.SHELL).forDirectional();
	}

	@Override
	public EntityType<? extends AbstractBigCannonProjectile> getAssociatedEntityType() {
		return RadarAddonMod.NAVAL_AP_SHOT_ENTITY.get();
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return null;
	}
}
