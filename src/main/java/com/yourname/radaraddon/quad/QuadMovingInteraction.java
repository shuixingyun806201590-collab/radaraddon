package com.yourname.radaraddon.quad;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.behaviour.MovingInteractionBehaviour;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;

/** Create supplies a block address; derive the actual clicked quadrant from the server player's ray. */
public final class QuadMovingInteraction extends MovingInteractionBehaviour {
    @Override public boolean handlePlayerInteraction(Player player,InteractionHand hand,BlockPos local,AbstractContraptionEntity entity) {
        if(player.level().isClientSide) return true;
        if(!(player.level() instanceof ServerLevel level) || entity.level()!=level) return false;
        var mount=new QuadMount(level,entity,local);var frame=mount.frame();if(frame==null) return false;
        var eye=player.getEyePosition();double reach=player.getAttributeValue(net.minecraftforge.common.ForgeMod.BLOCK_REACH.get());
        var from=mount.localPoint(eye);var to=mount.localPoint(eye.add(player.getViewVector(1).scale(reach)));
        if(from==null || to==null) return false;
        var hit=new AABB(local).inflate(0.001).clip(from,to);if(hit.isEmpty()) return false;
        int slot=QuadSlots.slot(frame.getBlockState().getValue(QuadFrameBlock.FACING),local,hit.get());
        return QuadFrameBlock.interact(mount,slot,player,hand)!=InteractionResult.PASS;
    }
}
