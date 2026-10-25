package com.verr1.taov.foundation.client.info_display;

import com.verr1.taov.blocks.player_helm.PlayerHelmBlockEntity;
import com.verr1.taov.foundation.client.info_display.info_getter.NetInfoGetter;
import com.verr1.taov.index.blocks.TaovMainBlocks;
import java.awt.Color;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

public class HelmGridGuiObject extends GridGuiObject<PlayerHelmBlockEntity> {
   private float cd = 0.0F;
   private float thrust = 0.0F;

   public HelmGridGuiObject(BlockPos boundPosition) {
      super(boundPosition);
   }

   public HelmGridGuiObject(PlayerHelmBlockEntity be) {
      super(be.m_58899_());
   }

   @Override
   protected void tick() {
      super.tick();
      this.computeCd();
   }

   protected void computeCd() {
      NetInfoGetter.Entry entry = NetInfoGetter.requestAndGetEntry(this.boundPosition());
      this.cd = entry.value();
      this.thrust = entry.value2();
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
   protected Class<PlayerHelmBlockEntity> clazz() {
      return PlayerHelmBlockEntity.class;
   }

   protected float numberProgress(@Nullable PlayerHelmBlockEntity blockEntity) {
      return this.thrust;
   }

   protected float numberProgress2(@Nullable PlayerHelmBlockEntity blockEntity) {
      return this.cd;
   }

   protected int barProgress(@Nullable PlayerHelmBlockEntity blockEntity) {
      return 0;
   }
}
