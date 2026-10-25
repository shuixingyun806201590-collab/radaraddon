package com.verr1.taov.blocks.rocket_rack.multiple;

import com.verr1.taov.blocks.rocket_rack.SingleTossRackBlock;
import com.verr1.taov.index.blocks.TaovWeaponBlockEntities;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;

public class RocketPodBlock extends SingleTossRackBlock<RocketPodBlockEntity> {
   public static final String ID = "rocket_pod";

   public RocketPodBlock(Properties property) {
      super(property);
   }

   public Class<RocketPodBlockEntity> getBlockEntityClass() {
      return RocketPodBlockEntity.class;
   }

   public BlockEntityType<? extends RocketPodBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends RocketPodBlockEntity>)TaovWeaponBlockEntities.ROCKET_POD.get();
   }

   @Override
   protected boolean filterItem(ItemStack is) {
      return RocketPodTubeBlock.filterItem(is);
   }
}
