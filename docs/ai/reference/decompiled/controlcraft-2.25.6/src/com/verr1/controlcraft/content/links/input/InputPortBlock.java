package com.verr1.controlcraft.content.links.input;

import com.simibubi.create.foundation.gui.ScreenOpener;
import com.verr1.controlcraft.content.gui.factory.CimulinkUIFactory;
import com.verr1.controlcraft.content.links.CimulinkBlock;
import com.verr1.controlcraft.foundation.api.common.ISignalAcceptor;
import com.verr1.controlcraft.registry.CimulinkBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

public class InputPortBlock extends CimulinkBlock<InputPortBlockEntity> implements ISignalAcceptor {
   public static final String ID = "input_link";

   public InputPortBlock(Properties p) {
      super(p);
   }

   public void m_6861_(BlockState state, Level worldIn, BlockPos pos, Block blockIn, BlockPos fromPos, boolean isMoving) {
      ISignalAcceptor.super.onNeighborChanged(state, worldIn, pos, blockIn, fromPos, isMoving);
   }

   @OnlyIn(Dist.CLIENT)
   @Override
   public void displayScreen(BlockPos p) {
      ScreenOpener.open(CimulinkUIFactory.createInputScreen(p));
   }

   public Class<InputPortBlockEntity> getBlockEntityClass() {
      return InputPortBlockEntity.class;
   }

   public BlockEntityType<? extends InputPortBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends InputPortBlockEntity>)CimulinkBlockEntities.INPUT_BLOCKENTITY.get();
   }
}
