package com.verr1.taov.unstable.blocks.monitor;

import com.simibubi.create.foundation.block.IBE;
import com.simibubi.create.foundation.gui.ScreenOpener;
import com.verr1.taov.index.blocks.TaovAIBlockEntities;
import com.verr1.taov.unstable.ai.ui.AIUIFactory;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.block.state.StateDefinition.Builder;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.jetbrains.annotations.NotNull;

public class MonitorBlock extends DirectionalBlock implements IBE<MonitorBlockEntity> {
   public static final String ID = "ai_monitor";

   public MonitorBlock(Properties p_49795_) {
      super(p_49795_.m_60913_(-1.0F, 3600000.0F));
   }

   protected void m_7926_(Builder<Block, BlockState> builder) {
      super.m_7926_(builder);
      builder.m_61104_(new Property[]{f_52588_});
   }

   public Class<MonitorBlockEntity> getBlockEntityClass() {
      return MonitorBlockEntity.class;
   }

   @OnlyIn(Dist.CLIENT)
   public void displayScreen(BlockPos p) {
      ScreenOpener.open(AIUIFactory.createMonitorScreen(p));
   }

   @NotNull
   public InteractionResult m_6227_(BlockState state, Level worldIn, BlockPos pos, Player player, InteractionHand handIn, BlockHitResult hit) {
      if (worldIn.f_46443_ && handIn == InteractionHand.MAIN_HAND && player.m_21120_(InteractionHand.MAIN_HAND).m_41619_() && !player.m_6144_()) {
         this.displayScreen(pos);
         return InteractionResult.SUCCESS;
      } else {
         return InteractionResult.PASS;
      }
   }

   public BlockEntityType<? extends MonitorBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends MonitorBlockEntity>)TaovAIBlockEntities.AI_MONITOR_BLOCKENTITY.get();
   }
}
