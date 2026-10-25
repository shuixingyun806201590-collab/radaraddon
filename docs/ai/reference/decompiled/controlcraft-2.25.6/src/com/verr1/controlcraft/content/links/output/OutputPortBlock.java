package com.verr1.controlcraft.content.links.output;

import com.simibubi.create.foundation.gui.ScreenOpener;
import com.verr1.controlcraft.content.gui.factory.CimulinkUIFactory;
import com.verr1.controlcraft.content.links.CimulinkBlock;
import com.verr1.controlcraft.registry.CimulinkBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.jetbrains.annotations.NotNull;

public class OutputPortBlock extends CimulinkBlock<OutputPortBlockEntity> {
   public static final String ID = "output_link";

   public OutputPortBlock(Properties p) {
      super(p);
   }

   @OnlyIn(Dist.CLIENT)
   @Override
   public void displayScreen(BlockPos p) {
      ScreenOpener.open(CimulinkUIFactory.createOutputScreen(p));
   }

   public boolean m_7899_(@NotNull BlockState p_60571_) {
      return true;
   }

   public int m_6378_(@NotNull BlockState state, @NotNull BlockGetter blockAccess, @NotNull BlockPos pos, @NotNull Direction side) {
      return this.getBlockEntityOptional(blockAccess, pos).map(OutputPortBlockEntity::getOutputSignal).orElse(0);
   }

   public Class<OutputPortBlockEntity> getBlockEntityClass() {
      return OutputPortBlockEntity.class;
   }

   public BlockEntityType<? extends OutputPortBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends OutputPortBlockEntity>)CimulinkBlockEntities.OUTPUT_BLOCKENTITY.get();
   }
}
