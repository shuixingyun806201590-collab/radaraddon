package com.verr1.taov.foundation.client.info_display;

import com.verr1.taov.blocks.player_helm.PlayerHelmKineticPortalBlockEntity;
import com.verr1.taov.index.blocks.TaovMainBlocks;
import java.awt.Color;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

public class HelmGridGuiObject extends GridGuiObject<PlayerHelmKineticPortalBlockEntity> {
   public HelmGridGuiObject(BlockPos boundPosition) {
      super(boundPosition);
   }

   public HelmGridGuiObject(PlayerHelmKineticPortalBlockEntity be) {
      super(be.m_58899_());
   }

   @Override
   protected ItemStack renderStack() {
      return TaovMainBlocks.PLAYER_HELM.asStack();
   }

   @Override
   protected Color barColor() {
      return Color.GREEN;
   }

   @Override
   protected int layoutPriority() {
      return 0;
   }

   @Override
   protected Class<PlayerHelmKineticPortalBlockEntity> clazz() {
      return PlayerHelmKineticPortalBlockEntity.class;
   }

   protected int barProgress(@Nullable PlayerHelmKineticPortalBlockEntity blockEntity) {
      float speed = blockEntity != null ? blockEntity.getSpeed() / 256.0F : 0.0F;
      return speed >= 1.0F ? 100 : (int)(speed * 100.0F);
   }
}
