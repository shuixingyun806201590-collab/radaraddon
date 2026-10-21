package com.yourname.radaraddon.crane;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.behaviour.MovingInteractionBehaviour;
import com.yourname.radaraddon.ordnance.OrdinanceTelCargoOps;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;

/** Right click on a crane hook that is part of a structure: grab / release the cargo below it. Top-level class. */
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
            OrdinanceTelCargoOps.toggle(contraptionEntity, localPos, sp);
        }
        return true;
    }
}
