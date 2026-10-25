package com.verr1.controlcraft.content.links.integration;

import com.simibubi.create.foundation.gui.ScreenOpener;
import com.verr1.controlcraft.content.gui.factory.CimulinkUIFactory;
import com.verr1.controlcraft.content.links.CimulinkBlock;
import com.verr1.controlcraft.registry.CimulinkBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.jetbrains.annotations.NotNull;

public class CircuitBlock extends CimulinkBlock<CircuitBlockEntity> {
   public static final String ID = "circuit";

   public CircuitBlock(Properties p) {
      super(p);
   }

   @OnlyIn(Dist.CLIENT)
   @Override
   public void displayScreen(BlockPos p) {
      ScreenOpener.open(CimulinkUIFactory.createIntegratedScreen(p));
   }

   @NotNull
   @Override
   public InteractionResult m_6227_(BlockState state, Level worldIn, BlockPos pos, Player player, InteractionHand handIn, BlockHitResult hit) {
      if (worldIn.f_46443_ && handIn == InteractionHand.MAIN_HAND && player.m_21120_(InteractionHand.MAIN_HAND).m_41619_() && player.m_6144_()) {
         this.displayScreen(pos);
         return InteractionResult.SUCCESS;
      } else if (!worldIn.f_46443_ && handIn == InteractionHand.MAIN_HAND && player.m_21120_(InteractionHand.MAIN_HAND).m_41619_() && !player.m_6144_()) {
         this.withBlockEntityDo(worldIn, pos, be -> be.openScreen(player));
         return InteractionResult.SUCCESS;
      } else {
         return InteractionResult.PASS;
      }
   }

   public Class<CircuitBlockEntity> getBlockEntityClass() {
      return CircuitBlockEntity.class;
   }

   public BlockEntityType<? extends CircuitBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends CircuitBlockEntity>)CimulinkBlockEntities.CIRCUIT_BLOCKENTITY.get();
   }
}
