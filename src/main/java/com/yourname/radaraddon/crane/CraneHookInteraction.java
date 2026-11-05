package com.yourname.radaraddon.crane;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.behaviour.MovingInteractionBehaviour;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;

/**
 * Right click on a crane hook that is part of a structure: on a hook level pull / put back a sling rope, sneak to let
 * the ropes go (LIFT, CraneRopeOps); otherwise (and with no ropes when sneaking) grab / release the cargo below it (C2).
 * Top-level class.
 */
public final class CraneHookInteraction extends MovingInteractionBehaviour {

    @Override
    public boolean handlePlayerInteraction(Player player, InteractionHand activeHand, BlockPos localPos,
            AbstractContraptionEntity contraptionEntity) {
        if (player == null || localPos == null || contraptionEntity == null) {
            return false;
        }
        if (player.level().isClientSide()) {
            return true;
        }
        if (player instanceof ServerPlayer sp) {
            CraneRopeOps.clickHook(sp, contraptionEntity, localPos);
        }
        return true;
    }
}
