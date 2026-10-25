package com.verr1.controlcraft.content.links.connector;

import com.simibubi.create.foundation.gui.ScreenOpener;
import com.verr1.controlcraft.content.gui.factory.CimulinkUIFactory;
import com.verr1.controlcraft.content.links.CimulinkBlock;
import com.verr1.controlcraft.registry.CimulinkBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

public class EasyConnectorBlock extends CimulinkBlock<EasyConnectorBlockEntity> {
   public static final String ID = "easy_connector";

   public EasyConnectorBlock(Properties p) {
      super(p);
   }

   @OnlyIn(Dist.CLIENT)
   @Override
   public void displayScreen(BlockPos p) {
      ScreenOpener.open(CimulinkUIFactory.createEasyConnector(p));
   }

   public Class<EasyConnectorBlockEntity> getBlockEntityClass() {
      return EasyConnectorBlockEntity.class;
   }

   public BlockEntityType<? extends EasyConnectorBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends EasyConnectorBlockEntity>)CimulinkBlockEntities.CONNECTOR_BLOCKENTITY.get();
   }
}
