package com.yourname.radaraddon.cannon.naval;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import rbasamoyai.createbigcannons.cannons.big_cannons.breeches.screw_breech.ScrewBreechBlockEntity;

/**
 * 舰炮螺闩 BE。厚管判定与身管同一套。顶层类。
 */
public class NavalScrewBreechBlockEntity extends ScrewBreechBlockEntity {

	public NavalScrewBreechBlockEntity(BlockEntityType<? extends ScrewBreechBlockEntity> type, BlockPos pos, BlockState state) {
		super(type, pos, state);
	}

	@Override
	public boolean blockCanHandle(StructureTemplate.StructureBlockInfo data) {
		return true;
	}
}
