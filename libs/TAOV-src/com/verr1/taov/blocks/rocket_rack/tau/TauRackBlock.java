package com.verr1.taov.blocks.rocket_rack.tau;

import com.verr1.taov.blocks.rocket_rack.SingleTossRackBlock;
import com.verr1.taov.index.blocks.TaovWeaponBlockEntities;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;

public class TauRackBlock extends SingleTossRackBlock<TauRackBlockEntity> {
   public static final String ID = "tau_rack";

   public TauRackBlock(Properties properties) {
      super(properties);
   }

   @Override
   protected boolean filterItem(ItemStack is) {
      return filterItemStatic(is);
   }

   public Class<TauRackBlockEntity> getBlockEntityClass() {
      return TauRackBlockEntity.class;
   }

   public BlockEntityType<? extends TauRackBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends TauRackBlockEntity>)TaovWeaponBlockEntities.TAU.get();
   }

   public static boolean filterItemStatic(ItemStack stack) {
      return stack.m_41720_() instanceof TauMissileBlockItem;
   }
}
