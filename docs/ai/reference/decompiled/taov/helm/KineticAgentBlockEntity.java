package com.verr1.taov.foundation.ship_control.kinetic_agent;

import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

public class KineticAgentBlockEntity extends KineticBlockEntity {
   public KineticAgentBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
   }

   public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
      super.addBehaviours(behaviours);
   }

   public float calculateStressApplied() {
      return super.calculateStressApplied();
   }

   public float getCurrentStress() {
      return this.stress;
   }
}
