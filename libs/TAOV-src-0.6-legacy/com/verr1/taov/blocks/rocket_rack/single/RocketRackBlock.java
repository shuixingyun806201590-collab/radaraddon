package com.verr1.taov.blocks.rocket_rack.single;

import com.cainiao1053.cbcmoreshells.CBCMSBlocks;
import com.cainiao1053.cbcmoreshells.munitions.racked_projectile.AbstractRackedRocketBlockItem;
import com.simibubi.create.foundation.gui.ScreenOpener;
import com.verr1.taov.blocks.rocket_rack.SingleTossRackBlock;
import com.verr1.taov.foundation.ui.TaovUI;
import com.verr1.taov.index.blocks.TaovWeaponBlockEntities;
import com.verr1.taov.index.blocks.TaovWeaponBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

public class RocketRackBlock extends SingleTossRackBlock<RocketRackBlockEntity> {
   public static final String ID = "rocket_rack";

   public RocketRackBlock(Properties properties) {
      super(properties);
   }

   public static BlockState getRenderedState(ItemStack itemStack) {
      return itemStack.m_41720_() instanceof AbstractRackedRocketBlockItem<?> r ? r.m_40614_().m_49966_() : null;
   }

   @OnlyIn(Dist.CLIENT)
   @Override
   public void displayScreen(BlockPos p) {
      ScreenOpener.open(TaovUI.createRocketRackScreen(p));
   }

   public Class<RocketRackBlockEntity> getBlockEntityClass() {
      return RocketRackBlockEntity.class;
   }

   public BlockEntityType<? extends RocketRackBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends RocketRackBlockEntity>)TaovWeaponBlockEntities.ROCKET_RACK.get();
   }

   @Override
   public boolean filterItem(ItemStack stack) {
      return stack.m_150930_(CBCMSBlocks.HE_ROCKET.m_5456_())
         || stack.m_150930_(CBCMSBlocks.APHE_ROCKET.m_5456_())
         || stack.m_150930_(CBCMSBlocks.HE_BOMB.m_5456_())
         || stack.m_150930_(CBCMSBlocks.APHE_BOMB.m_5456_())
         || stack.m_150930_(CBCMSBlocks.RACKED_TORPEDO.m_5456_())
         || stack.m_150930_(CBCMSBlocks.APHE_BOUNCING_BOMB.m_5456_())
         || stack.m_150930_(CBCMSBlocks.HE_BOUNCING_BOMB.m_5456_())
         || stack.m_150930_(TaovWeaponBlocks.HISPEED_ROCKET.m_5456_());
   }

   public static boolean isRocket(ItemStack stack) {
      return stack.m_41720_() instanceof AbstractRackedRocketBlockItem;
   }
}
