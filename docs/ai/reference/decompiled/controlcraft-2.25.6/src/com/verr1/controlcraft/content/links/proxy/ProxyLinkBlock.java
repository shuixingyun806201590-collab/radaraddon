package com.verr1.controlcraft.content.links.proxy;

import com.simibubi.create.foundation.gui.ScreenOpener;
import com.verr1.controlcraft.content.gui.factory.CimulinkUIFactory;
import com.verr1.controlcraft.content.links.CimulinkBlock;
import com.verr1.controlcraft.registry.CimulinkBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

public class ProxyLinkBlock extends CimulinkBlock<ProxyLinkBlockEntity> {
   public static final String ID = "link_proxy";

   public ProxyLinkBlock(Properties p) {
      super(p);
   }

   @OnlyIn(Dist.CLIENT)
   @Override
   public void displayScreen(BlockPos p) {
      ScreenOpener.open(CimulinkUIFactory.createProxyScreen(p));
   }

   public void m_6861_(BlockState state, Level world, BlockPos pos, Block otherBlock, BlockPos neighborPos, boolean isMoving) {
      if (!world.f_46443_) {
         Direction direction = Direction.m_122378_(
            neighborPos.m_123341_() - pos.m_123341_(), neighborPos.m_123342_() - pos.m_123342_(), neighborPos.m_123343_() - pos.m_123343_()
         );
         if (direction != null) {
            if (direction == ((Direction)state.m_61143_(f_52588_)).m_122424_()) {
               this.withBlockEntityDo(world, pos, be -> be.updateAttachedPlant(false));
            }
         }
      }
   }

   public Class<ProxyLinkBlockEntity> getBlockEntityClass() {
      return ProxyLinkBlockEntity.class;
   }

   public BlockEntityType<? extends ProxyLinkBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends ProxyLinkBlockEntity>)CimulinkBlockEntities.PROXY_BLOCKENTITY.get();
   }
}
