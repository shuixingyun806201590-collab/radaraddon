package com.verr1.controlcraft.content.links.signal;

import com.simibubi.create.foundation.gui.ScreenOpener;
import com.verr1.controlcraft.content.gui.factory.CimulinkUIFactory;
import com.verr1.controlcraft.content.links.CimulinkBlock;
import com.verr1.controlcraft.registry.CimulinkBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

public class DirectCurrentBlock extends CimulinkBlock<DirectCurrentBlockEntity> {
   public static final String ID = "dc";

   public DirectCurrentBlock(Properties p) {
      super(p);
   }

   @OnlyIn(Dist.CLIENT)
   @Override
   public void displayScreen(BlockPos p) {
      ScreenOpener.open(CimulinkUIFactory.createDCScreen(p));
   }

   public Class<DirectCurrentBlockEntity> getBlockEntityClass() {
      return DirectCurrentBlockEntity.class;
   }

   public BlockEntityType<? extends DirectCurrentBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends DirectCurrentBlockEntity>)CimulinkBlockEntities.DC_BLOCKENTITY.get();
   }
}
