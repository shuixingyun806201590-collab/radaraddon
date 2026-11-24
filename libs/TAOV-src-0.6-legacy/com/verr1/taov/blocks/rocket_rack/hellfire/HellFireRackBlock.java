package com.verr1.taov.blocks.rocket_rack.hellfire;

import com.verr1.taov.blocks.rocket_rack.SingleTossRackBlock;
import com.verr1.taov.compact.vmod.ICopyableHellFireRack;
import com.verr1.taov.index.blocks.TaovWeaponBlockEntities;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;

public class HellFireRackBlock extends SingleTossRackBlock<HellFireRackBlockEntity> implements ICopyableHellFireRack {
   public static final String ID = "hell_fire_rack";

   public HellFireRackBlock(Properties properties) {
      super(properties);
   }

   @Override
   protected boolean filterItem(ItemStack is) {
      return filterItemStatic(is);
   }

   public static boolean filterItemStatic(ItemStack is) {
      return is.m_41720_() instanceof HellFireMissileBlockItem;
   }

   public Class<HellFireRackBlockEntity> getBlockEntityClass() {
      return HellFireRackBlockEntity.class;
   }

   public BlockEntityType<? extends HellFireRackBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends HellFireRackBlockEntity>)TaovWeaponBlockEntities.HELL_FIRE.get();
   }
}
