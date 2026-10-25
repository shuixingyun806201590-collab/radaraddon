package com.verr1.taov.blocks.player_helm;

import com.verr1.taov.foundation.ship_control.kinetic_agent.KineticAgentBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

public class PlayerHelmKineticPortalBlockEntity extends KineticAgentBlockEntity {
   public PlayerHelmKineticPortalBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
   }
}
