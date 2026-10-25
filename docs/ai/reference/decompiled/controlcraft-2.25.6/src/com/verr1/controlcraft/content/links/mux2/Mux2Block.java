package com.verr1.controlcraft.content.links.mux2;

import com.simibubi.create.foundation.gui.ScreenOpener;
import com.verr1.controlcraft.content.gui.factory.CimulinkUIFactory;
import com.verr1.controlcraft.content.links.CimulinkBlock;
import com.verr1.controlcraft.registry.CimulinkBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

public class Mux2Block extends CimulinkBlock<Mux2BlockEntity> {
   public static final String ID = "mux";

   public Mux2Block(Properties p) {
      super(p);
   }

   @OnlyIn(Dist.CLIENT)
   @Override
   public void displayScreen(BlockPos p) {
      ScreenOpener.open(CimulinkUIFactory.createNameOnlyScreen(p));
   }

   public Class<Mux2BlockEntity> getBlockEntityClass() {
      return Mux2BlockEntity.class;
   }

   public BlockEntityType<? extends Mux2BlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends Mux2BlockEntity>)CimulinkBlockEntities.MUX_BLOCKENTITY.get();
   }
}
