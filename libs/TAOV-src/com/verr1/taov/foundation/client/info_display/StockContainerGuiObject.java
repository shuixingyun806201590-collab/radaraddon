package com.verr1.taov.foundation.client.info_display;

import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.taov.blocks.ship_stock_container.ShipStockContainerBlockEntity;
import com.verr1.taov.foundation.client.info_display.info_getter.NetInfoGetter;
import java.awt.Color;
import java.util.Optional;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

public class StockContainerGuiObject extends GridGuiObject<ShipStockContainerBlockEntity> {
   ItemStack stack = ItemStack.f_41583_;
   float progress = 0.0F;

   public StockContainerGuiObject(ShipStockContainerBlockEntity be) {
      super(be.m_58899_());
   }

   @Override
   protected void tick() {
      super.tick();
      this.stack = Optional.ofNullable(this.blockEntity()).map(ShipStockContainerBlockEntity::infoRenderedStack).orElse(ItemStack.f_41583_);
      this.progress = NetInfoGetter.requestAndGet(this.boundPosition());
   }

   @Override
   protected ItemStack renderStack() {
      return this.stack;
   }

   @Override
   protected Color barColor() {
      return Color.GREEN;
   }

   @Override
   protected int layoutPriority() {
      return 0;
   }

   protected float numberProgress(@Nullable ShipStockContainerBlockEntity blockEntity) {
      return -1.0F;
   }

   @Override
   protected Class<ShipStockContainerBlockEntity> clazz() {
      return ShipStockContainerBlockEntity.class;
   }

   protected int barProgress(@Nullable ShipStockContainerBlockEntity blockEntity) {
      return 100 - (int)(MathUtils.clamp((double)this.progress, 1.0) * 100.0);
   }
}
