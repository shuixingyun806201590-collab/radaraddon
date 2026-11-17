package com.yourname.radaraddon.grapple;

import com.simibubi.create.AllShapes;
import com.simibubi.create.foundation.utility.VoxelShaper;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import rbasamoyai.createbigcannons.munitions.big_cannon.AbstractBigCannonProjectile;
import rbasamoyai.createbigcannons.munitions.big_cannon.InertProjectileBlock;

/** GRP-1 grapple hook shell (loaded into the breech like a CBC shell; fired, it becomes {@link GrappleHookProjectile}). Top-level class. */
public class GrappleHookBlock extends InertProjectileBlock {
	public GrappleHookBlock(BlockBehaviour.Properties properties) {
		super(properties);
	}

	@Override
	protected VoxelShaper makeShapes() {
		return new AllShapes.Builder(Block.box(3, 0, 3, 13, 16, 13)).forDirectional();
	}

	@Override
	public EntityType<? extends AbstractBigCannonProjectile> getAssociatedEntityType() {
		return RadarAddonMod.GRAPPLE_HOOK_ENTITY.get();
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return null;
	}
}
