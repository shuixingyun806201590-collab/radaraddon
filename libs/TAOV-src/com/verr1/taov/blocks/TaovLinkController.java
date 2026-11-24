package com.verr1.taov.blocks;

import com.verr1.controlcraft.foundation.network.executors.CompoundTagPort;
import com.verr1.taov.foundation.constants.TaovNetKeys;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

public abstract class TaovLinkController<T> extends TaovBlockEntityBase implements ILinkController<T> {
   protected final ILinkController.Links subPositions = new ILinkController.Links(List.of());

   public TaovLinkController(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
      this.buildRegistry(TaovNetKeys.LINKS).withBasic(CompoundTagPort.of(this.subPositions::serialize, this.subPositions::deserialize)).register();
   }

   @Override
   public ILinkController.Links getLinks() {
      return this.subPositions;
   }

   public void clearLinks() {
      this.subPositions.clearLinks();
   }

   public void limitLinkNumbers(int maxNum) {
      this.subPositions.subList(maxNum);
   }

   @Override
   public abstract Class<T> clazz();
}
