package com.yourname.radaraddon.tankgun;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import rbasamoyai.createbigcannons.cannons.big_cannons.BigCannonBlockEntity;
import rbasamoyai.createbigcannons.cannons.big_cannons.BigCannonTubeBlock;
import rbasamoyai.createbigcannons.crafting.casting.CannonCastShape;

/**
 * TKG-1 tank gun barrel: a CBC tube of material {@link TankGunMaterial}, 6 px across (user 11-24: thinner than CBC:MW's
 * guns; CBC's standard barrel is 12 px for 203 mm, so a 120-125 mm gun is ~7 px), collision box = the model's outer
 * size. Model drawn along +y, turned by FACING as CBC's tubes. Its own block entity type (CBC's tube type lists only
 * CBC's blocks). Top-level class.
 */
public class TankGunBarrelBlock extends BigCannonTubeBlock {
	public TankGunBarrelBlock(BlockBehaviour.Properties properties) {
		super(properties, TankGunMaterial.get(), () -> CannonCastShape.MEDIUM, Block.box(5, 0, 5, 11, 16, 11));
	}

	@Override
	public BlockEntityType<? extends BigCannonBlockEntity> getBlockEntityType() {
		return RadarAddonMod.TANK_GUN_BARREL_BE.get();
	}
}
