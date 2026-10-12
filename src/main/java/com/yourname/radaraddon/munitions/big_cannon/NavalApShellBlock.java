package com.yourname.radaraddon.munitions.big_cannon;

import com.simibubi.create.AllShapes;
import com.simibubi.create.foundation.utility.VoxelShaper;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.cannon.naval.NavalCannonShapes;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import rbasamoyai.createbigcannons.index.CBCMunitionPropertiesHandlers;
import rbasamoyai.createbigcannons.munitions.big_cannon.FuzedBlockEntity;
import rbasamoyai.createbigcannons.munitions.big_cannon.SimpleShellBlock;
import rbasamoyai.createbigcannons.munitions.big_cannon.config.BigCannonCommonShellProperties;

public class NavalApShellBlock extends SimpleShellBlock<NavalApShellProjectile> {

	public NavalApShellBlock(BlockBehaviour.Properties properties) {
		super(properties);
	}

	@Override
	protected VoxelShaper makeShapes() {
		return new AllShapes.Builder(NavalCannonShapes.SHELL).forDirectional();
	}

	@Override
	public EntityType<? extends NavalApShellProjectile> getAssociatedEntityType() {
		return RadarAddonMod.NAVAL_AP_SHELL_ENTITY.get();
	}

	@Override
	public boolean isBaseFuze() {
		BigCannonCommonShellProperties props = CBCMunitionPropertiesHandlers.COMMON_SHELL_BIG_CANNON_PROJECTILE
				.getPropertiesOf(this.getAssociatedEntityType());
		return props != null && props.fuze().baseFuze();
	}

	@Override
	public BlockEntityType<? extends FuzedBlockEntity> getBlockEntityType() {
		return RadarAddonMod.NAVAL_FUZED_SHELL_BE.get();
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return this.getBlockEntityType().create(pos, state);
	}
}
