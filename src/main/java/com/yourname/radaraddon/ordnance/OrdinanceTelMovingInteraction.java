package com.yourname.radaraddon.ordnance;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.behaviour.MovingInteractionBehaviour;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;

/**
 * 一级 Contraption 上的二级 {@code ordinance_tel}：空手组装，潜行开 GUI 拧角。必须顶层类。
 */
public final class OrdinanceTelMovingInteraction extends MovingInteractionBehaviour {

	@Override
	public boolean handlePlayerInteraction(Player player, InteractionHand activeHand, BlockPos localPos,
			AbstractContraptionEntity contraptionEntity) {
		if (player == null || localPos == null || contraptionEntity == null) {
			return false;
		}
		if (player.level() != null && player.level().isClientSide()) {
			return true;
		}
		if (activeHand != null && player.getItemInHand(activeHand) != null && !player.getItemInHand(activeHand).isEmpty()) {
			return false;
		}
		if (player.isShiftKeyDown() || OrdinanceTelNestOps.nestPassengerAssembled(contraptionEntity, localPos)) {
			return OrdinanceTelNestOps.openNestGui(player, contraptionEntity, localPos);
		}
		return OrdinanceTelNestOps.assembleNestAt(contraptionEntity, localPos);
	}
}
