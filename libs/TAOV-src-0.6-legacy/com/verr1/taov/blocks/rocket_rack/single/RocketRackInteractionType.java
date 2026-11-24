package com.verr1.taov.blocks.rocket_rack.single;

import com.simibubi.create.content.kinetics.mechanicalArm.ArmInteractionPoint;
import com.simibubi.create.content.kinetics.mechanicalArm.ArmInteractionPointType;
import com.simibubi.create.content.kinetics.mechanicalArm.AllArmInteractionPointTypes.DepositOnlyArmInteractionPoint;
import com.verr1.taov.index.blocks.TaovWeaponBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.items.IItemHandler;
import org.jetbrains.annotations.Nullable;

public class RocketRackInteractionType extends ArmInteractionPointType {
   public RocketRackInteractionType(ResourceLocation id) {
      super(id);
   }

   public boolean canCreatePoint(Level level, BlockPos pos, BlockState state) {
      return state.m_60713_((Block)TaovWeaponBlocks.ROCKET_RACK.get());
   }

   @Nullable
   public ArmInteractionPoint createPoint(Level level, BlockPos pos, BlockState state) {
      return new DepositOnlyArmInteractionPoint(this, level, pos, state) {
         @Nullable
         protected IItemHandler getHandler() {
            if (!this.cachedHandler.isPresent()) {
               BlockEntity be = this.level.m_7702_(this.pos);
               if (be == null) {
                  return null;
               }

               this.cachedHandler = be.getCapability(ForgeCapabilities.ITEM_HANDLER, Direction.UP);
            }

            return (IItemHandler)this.cachedHandler.orElse(null);
         }
      };
   }
}
