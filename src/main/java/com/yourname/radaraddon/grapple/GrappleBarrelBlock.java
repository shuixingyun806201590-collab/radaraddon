package com.yourname.radaraddon.grapple;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import rbasamoyai.createbigcannons.cannons.big_cannons.BigCannonBlockEntity;
import rbasamoyai.createbigcannons.cannons.big_cannons.BigCannonTubeBlock;
import rbasamoyai.createbigcannons.crafting.casting.CannonCastShape;

/**
 * GRP-1 narrow barrel of the grapple cannon: a CBC tube of material {@link GrappleMaterial}, very small bore, its own
 * block entity (loads only the grapple hook). Model drawn along +y, turned by FACING as CBC's tubes. Top-level class.
 */
public class GrappleBarrelBlock extends BigCannonTubeBlock {
	public GrappleBarrelBlock(BlockBehaviour.Properties properties) {
		super(properties, GrappleMaterial.get(), () -> CannonCastShape.VERY_SMALL, Block.box(4, 0, 4, 12, 16, 12));
	}

	@Override
	public BlockEntityType<? extends BigCannonBlockEntity> getBlockEntityType() {
		return RadarAddonMod.GRAPPLE_BARREL_BE.get();
	}
}
