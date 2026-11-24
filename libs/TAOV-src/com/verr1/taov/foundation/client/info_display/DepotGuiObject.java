package com.verr1.taov.foundation.client.info_display;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.logistics.depot.DepotBlockEntity;
import java.awt.Color;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

public class DepotGuiObject extends GridGuiObject<DepotBlockEntity> {
   ItemStack stack = ItemStack.f_41583_;

   public DepotGuiObject(DepotBlockEntity be) {
      super(be.m_58899_());
   }

   public DepotGuiObject(BlockPos boundPosition) {
      super(boundPosition);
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

   @Override
   protected void tick() {
      super.tick();
      this.stack = Optional.ofNullable(this.blockEntity()).<ItemStack>map(DepotBlockEntity::getHeldItem).orElse(AllBlocks.DEPOT.asStack());
   }

   protected float numberProgress(@Nullable DepotBlockEntity blockEntity) {
      return -1.0F;
   }

   @Override
   protected Class<DepotBlockEntity> clazz() {
      return DepotBlockEntity.class;
   }

   protected int barProgress(@Nullable DepotBlockEntity blockEntity) {
      return 0;
   }
}
