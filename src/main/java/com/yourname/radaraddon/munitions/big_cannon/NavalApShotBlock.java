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

	/** NG-P0/N4：外观照旧（沿朝向 2 格 / 加粗），碰撞收回 1 格，不再伸进装填路径或邻格。 */
	@Override
	public net.minecraft.world.phys.shapes.VoxelShape getCollisionShape(net.minecraft.world.level.block.state.BlockState state,
			net.minecraft.world.level.BlockGetter level, net.minecraft.core.BlockPos pos,
			net.minecraft.world.phys.shapes.CollisionContext context) {
		return net.minecraft.world.phys.shapes.Shapes.block();
	}
}
