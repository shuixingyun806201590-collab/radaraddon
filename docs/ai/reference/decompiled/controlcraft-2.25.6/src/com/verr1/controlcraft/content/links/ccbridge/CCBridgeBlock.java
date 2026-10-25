package com.verr1.controlcraft.content.links.ccbridge;

import com.simibubi.create.foundation.gui.ScreenOpener;
import com.verr1.controlcraft.content.gui.factory.CimulinkUIFactory;
import com.verr1.controlcraft.content.links.CimulinkBlock;
import com.verr1.controlcraft.registry.CimulinkBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

public class CCBridgeBlock extends CimulinkBlock<CCBridgeBlockEntity> {
   public static final String ID = "cc_bridge";

   public CCBridgeBlock(Properties p) {
      super(p);
   }

   @OnlyIn(Dist.CLIENT)
   @Override
   public void displayScreen(BlockPos p) {
      ScreenOpener.open(CimulinkUIFactory.createNameOnlyScreen(p));
   }

   public Class<CCBridgeBlockEntity> getBlockEntityClass() {
      return CCBridgeBlockEntity.class;
   }

   public BlockEntityType<? extends CCBridgeBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends CCBridgeBlockEntity>)CimulinkBlockEntities.BRIDGE_BLOCKENTITY.get();
   }
}
