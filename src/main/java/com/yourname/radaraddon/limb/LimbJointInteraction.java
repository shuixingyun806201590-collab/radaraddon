package com.yourname.radaraddon.limb;

import com.simibubi.create.AllItems;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.behaviour.MovingInteractionBehaviour;
import com.yourname.radaraddon.crane.rig.CranePartEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;

/**
 * LIMB-8 (user 11-18: a segment's decoration edited on its own): a wrench on a joint of an assembled leg asks its base to
 * put that joint's segment back into blocks (the base does it in its next tick, LimbBaseBlockEntity#requestEditOut - not
 * inside Create's interaction with the very entity it takes apart). Both sides answer true so the hand swings; the
 * server asks. Registered for every limb hinge block (LimbSegmentEdit#commonSetup); a leg assembled before that carries no
 * such behaviour until it is assembled again. Top-level class.
 */
public final class LimbJointInteraction extends MovingInteractionBehaviour {
	@Override
	public boolean handlePlayerInteraction(Player player, InteractionHand hand, BlockPos localPos, AbstractContraptionEntity entity) {
		if (!(entity instanceof CranePartEntity part) || !AllItems.WRENCH.isIn(player.getItemInHand(hand))) {
			return false;
		}
		BlockPos owner = part.owner();
		if (owner == null || !(player.level().getBlockEntity(owner) instanceof LimbBaseBlockEntity be)) {
			return false;
		}
		int j = be.partIndex(part.getUUID());
		if (j < 0) {
			return false;
		}
		if (!player.level().isClientSide() && player instanceof ServerPlayer sp) {
			be.requestEditOut(j, sp);
		}
		return true;
	}
}
