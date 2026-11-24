package com.verr1.taov.foundation.client.info_display;

import java.awt.Color;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.fluids.IFluidTank;
import org.jetbrains.annotations.Nullable;

public class FluidGridGuiObject<T extends BlockEntity & IFluidTank> extends GridGuiObject<T> {
   private final ItemStack renderStack;
   private final int layoutPriority;
   private final Class<T> clazz;

   public FluidGridGuiObject(T be, ItemStack renderStack, int layoutPriority) {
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
   protected float numberProgress(@Nullable T blockEntity) {
      return -1.0F;
   }

   @Override
   protected int layoutPriority() {
      return this.layoutPriority;
   }

   @Override
   protected Class<T> clazz() {
      return this.clazz;
   }

   @Override
   protected int barProgress(@Nullable T blockEntity) {
      if (blockEntity == null) {
         return 0;
      } else {
         int fluidAmount = blockEntity.getFluidAmount();
         int fluidCapacity = blockEntity.getCapacity();
         return (int)((float)fluidAmount / (float)fluidCapacity);
      }
   }
}
