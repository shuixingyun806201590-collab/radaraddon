package com.verr1.taov.foundation.client.info_display;

import java.awt.Color;
import java.util.Optional;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

public class GeneralInfoProvGuiObject<T extends BlockEntity & InfoProvider> extends GridGuiObject<T> {
   private final ItemStack renderStack;
   private final int layoutPriority;
   private final Class<T> clazz;

   public GeneralInfoProvGuiObject(T be, ItemStack renderStack, int layoutPriority) {
      super(be.m_58899_());
      this.renderStack = renderStack;
      this.layoutPriority = layoutPriority;
      this.clazz = (Class<T>)be.getClass();
   }

   @Override
   protected ItemStack renderStack() {
      return this.renderStack;
   }

   @Override
   protected Color barColor() {
      return Color.GREEN;
   }

   @Override
   protected int layoutPriority() {
      return this.layoutPriority;
   }

   @Override
   protected float numberProgress(@Nullable T blockEntity) {
      return -1.0F;
   }

   @Override
   protected Class<T> clazz() {
      return this.clazz;
   }

   @Override
   protected int barProgress(@Nullable T blockEntity) {
      return Optional.<BlockEntity>ofNullable(blockEntity).map(rec$ -> ((InfoProvider)rec$).getProgress()).map(f -> f * 100.0F).map(Float::intValue).orElse(0);
   }
}
