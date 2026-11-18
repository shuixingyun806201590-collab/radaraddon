package com.yourname.radaraddon.grapple;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import rbasamoyai.createbigcannons.cannons.big_cannons.BigCannonBlockEntity;

/**
 * GRP-1 grapple barrel block entity: the barrel holds only the grapple hook (no powder, no other shell - review r1
 * item 7: otherwise a cheap quick-firing big gun). CBC's own checks (axis, empty) still apply. Top-level class.
 */
public class GrappleBarrelBlockEntity extends BigCannonBlockEntity {
	public GrappleBarrelBlockEntity(BlockEntityType<? extends BigCannonBlockEntity> type, BlockPos pos, BlockState state) {
		super(type, pos, state);
	}

	@Override
	public boolean canLoadBlock(StructureTemplate.StructureBlockInfo info) {
		return info != null && GrappleCannons.loadable(info.state()) && super.canLoadBlock(info);
	}
}
