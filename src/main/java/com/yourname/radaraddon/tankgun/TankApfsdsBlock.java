package com.yourname.radaraddon.tankgun;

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

/**
 * TKG-1 unitary APFSDS round (fin-stabilised dart + its brass case, one block): a CBC inert projectile block, 8 x 8 px
 * across, 16 long. Rammed into the tank breech on its own; its propellant is the {@code added_charge_power} of its
 * ballistics file (data/radaraddon/munition_properties/projectiles/tank_apfsds_round.json), so no powder goes in and no
 * case comes out. No block entity (as {@code NavalApShotBlock}: CBC's projectile block entity type lists only CBC's
 * blocks). Top-level class.
 */
public class TankApfsdsBlock extends InertProjectileBlock {
	public TankApfsdsBlock(BlockBehaviour.Properties properties) {
		super(properties);
	}

	@Override
	protected VoxelShaper makeShapes() {
		return new AllShapes.Builder(Block.box(4, 0, 4, 12, 16, 12)).forDirectional();
	}

	@Override
	public EntityType<? extends AbstractBigCannonProjectile> getAssociatedEntityType() {
		return RadarAddonMod.TANK_APFSDS_ENTITY.get();
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return null;
	}
}
