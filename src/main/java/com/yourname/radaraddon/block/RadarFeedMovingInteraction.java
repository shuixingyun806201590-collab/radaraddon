package com.yourname.radaraddon.block;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.behaviour.MovingInteractionBehaviour;
import com.yourname.radaraddon.block.entity.RadarAntennaBlockEntity;
import com.yourname.radaraddon.network.SafeClientDispatch;
import com.yourname.radaraddon.radar.RadarFeedOpenSnap;
import com.yourname.radaraddon.radar.RadarFeedOps;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * 组装后的馈源右键开 GUI。必须顶层类。
 */
public final class RadarFeedMovingInteraction extends MovingInteractionBehaviour {

    @Override
    public boolean handlePlayerInteraction(Player player, InteractionHand activeHand, BlockPos localPos,
                                           AbstractContraptionEntity contraptionEntity) {
        if (player == null || localPos == null || contraptionEntity == null) {
            return false;
        }
        if (activeHand != null && activeHand != InteractionHand.MAIN_HAND) {
            return false;
        }
        if (player.level() != null && player.level().isClientSide()) {
            CompoundTag nbt = RadarFeedOps.feedNbt(contraptionEntity, localPos);
            BlockPos antenna = RadarFeedOps.controllerPos(contraptionEntity);
            int w = 1;
            int h = 1;
            int blocks = 1;
            float along = 4f;
            if (player.level() != null && antenna != null) {
                BlockEntity be = ExistingBlockEntities.get(player.level(), antenna);
                if (be instanceof RadarAntennaBlockEntity ant) {
                    ant.refreshAperturePublic();
                    w = ant.apertureW();
                    h = ant.apertureH();
                    blocks = ant.apertureBlocks();
                    along = ant.feedAlong();
                }
            }
            RadarFeedOpenSnap snap = new RadarFeedOpenSnap(
                    antenna != null ? antenna : BlockPos.ZERO,
                    contraptionEntity.getId(),
                    localPos,
                    RadarFeedOps.ghzOf(nbt),
                    RadarFeedOps.hpbwOf(nbt),
                    w, h, blocks, along);
            SafeClientDispatch.run("com.yourname.radaraddon.client.RadarFeedClientHooks",
                    "open", RadarFeedOpenSnap.class, snap);
            return true;
        }
        return true;
    }
}
