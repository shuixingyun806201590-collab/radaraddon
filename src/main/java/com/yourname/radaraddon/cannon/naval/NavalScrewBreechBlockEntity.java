package com.yourname.radaraddon.cannon.naval;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import rbasamoyai.createbigcannons.cannons.big_cannons.IBigCannonBlockEntity;
import rbasamoyai.createbigcannons.cannons.big_cannons.breeches.screw_breech.ScrewBreechBlock;
import rbasamoyai.createbigcannons.cannons.big_cannons.breeches.screw_breech.ScrewBreechBlockEntity;
import rbasamoyai.createbigcannons.cannons.big_cannons.cannon_end.BigCannonEnd;

/**
 * 舰炮螺闩 BE。厚管判定与身管同一套。顶层类。
 * <p>
 * 用户 11-01：装填机从炮尾推药包，无论几包，最后一包总停在炮膛门口（1 包时一包都进不去）。
 * CBC 螺闩 {@code canLoadBlock} 恒为 false：推弹头/推杆进不了螺闩这一格，弹药列就停在推弹头前一格，
 * 最后一包卡在螺闩格。开闩时放行装填器（推弹头、清膛头、推杆），让最后一包被推进药室；弹药本身仍按 CBC 原判定。
 */
public class NavalScrewBreechBlockEntity extends ScrewBreechBlockEntity {

	public NavalScrewBreechBlockEntity(BlockEntityType<? extends ScrewBreechBlockEntity> type, BlockPos pos, BlockState state) {
		super(type, pos, state);
	}

	@Override
	public boolean blockCanHandle(StructureTemplate.StructureBlockInfo data) {
		return true;
	}

	@Override
	public boolean canLoadBlock(StructureTemplate.StructureBlockInfo blockInfo) {
		if (loaderMayPass(blockInfo)) {
			return true;
		}
		return super.canLoadBlock(blockInfo);
	}

	/** 开闩、格内空、沿炮轴的装填器才放行。 */
	private boolean loaderMayPass(StructureTemplate.StructureBlockInfo blockInfo) {
		BlockState state = this.getBlockState();
		if (blockInfo == null || !state.hasProperty(ScrewBreechBlock.OPEN)
				|| state.getValue(ScrewBreechBlock.OPEN) != BigCannonEnd.OPEN
				|| this.cannonBehavior() == null
				|| !this.cannonBehavior().block().state().isAir()) {
			return false;
		}
		Direction facing = state.getValue(BlockStateProperties.FACING);
		return IBigCannonBlockEntity.isValidLoader(facing.getAxis(), blockInfo);
	}
}
