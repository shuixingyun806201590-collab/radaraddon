package com.yourname.radaraddon.cannon.naval;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import rbasamoyai.createbigcannons.cannons.big_cannons.BigCannonBlockEntity;

/**
 * 舰炮身管/药室 BE。CBC 薄管 {@code blockCanHandle} 看 thick_tubing，海猴包炸膛率 20%/药。
 * 舰炮整段当厚管，8 包内不因薄管抽检炸膛。顶层类。
 */
public class NavalCannonBlockEntity extends BigCannonBlockEntity {

	public NavalCannonBlockEntity(BlockEntityType<? extends BigCannonBlockEntity> type, BlockPos pos, BlockState state) {
		super(type, pos, state);
	}

	@Override
	public boolean blockCanHandle(StructureTemplate.StructureBlockInfo data) {
		return true;
	}
}
