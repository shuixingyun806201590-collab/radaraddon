package com.yourname.radaraddon.bread.cannon;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.Contraption;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;

/**
 * 组装件挂架命中。必须独立顶层类，禁止 {@code ContraptionRackAccess$Hit}。
 */
public record ContraptionRackHit(AbstractContraptionEntity ace, Contraption contraption, BlockPos local,
		StructureBlockInfo info, BlockPos original) {
}
