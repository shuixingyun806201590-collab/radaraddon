package com.verr1.taov.foundation.client.info_display;

import com.verr1.taov.foundation.client.info_display.info_getter.NetInfoGetter;
import java.awt.Color;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountBlockEntity;
import rbasamoyai.createbigcannons.index.CBCBlocks;

public class CannonMountGuiObject extends GridGuiObject<CannonMountBlockEntity> {
   private float cd = 0.0F;
   private float reload = 0.0F;

   public CannonMountGuiObject(CannonMountBlockEntity be) {
      this(be.m_58899_());
   }

   public CannonMountGuiObject(BlockPos pos) {
      super(pos);
   }

   @Override
   protected ItemStack renderStack() {
      return CBCBlocks.CANNON_MOUNT.asStack();
   }

   @Override
   protected void tick() {
      super.tick();
      this.computeCd();
   }

   protected void computeCd() {
      NetInfoGetter.Entry entry = NetInfoGetter.requestAndGetEntry(this.boundPosition());
      this.reload = entry.value();
      this.cd = entry.value2();
   }

   protected float numberProgress(@Nullable CannonMountBlockEntity blockEntity) {
      return this.reload;
   }

   protected float numberProgress2(@Nullable CannonMountBlockEntity blockEntity) {
      return this.cd;
   }

   @Override
   protected Color barColor() {
      return Color.GREEN;
   }

   @Override
   protected int layoutPriority() {
      return 1;
   }

   @Override
   protected Class<CannonMountBlockEntity> clazz() {
      return CannonMountBlockEntity.class;
   }

   protected int barProgress(@Nullable CannonMountBlockEntity blockEntity) {
      return 0;
   }
}
