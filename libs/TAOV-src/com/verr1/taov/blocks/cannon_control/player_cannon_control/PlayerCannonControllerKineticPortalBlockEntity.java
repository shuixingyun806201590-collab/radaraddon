package com.verr1.taov.blocks.cannon_control.player_cannon_control;

import com.verr1.taov.foundation.ship_control.kinetic_agent.KineticAgentBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

public class PlayerCannonControllerKineticPortalBlockEntity extends KineticAgentBlockEntity {
   public PlayerCannonControllerKineticPortalBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
   }
}
