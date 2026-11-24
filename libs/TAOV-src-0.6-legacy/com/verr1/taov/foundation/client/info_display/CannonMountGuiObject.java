package com.verr1.taov.foundation.client.info_display;

import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.taov.foundation.client.info_display.info_getter.NetInfoGetter;
import java.awt.Color;
import java.lang.reflect.Field;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;
import rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountBlockEntity;
import rbasamoyai.createbigcannons.config.CBCConfigs;
import rbasamoyai.createbigcannons.index.CBCBlocks;

public class CannonMountGuiObject extends GridGuiObject<CannonMountBlockEntity> {
   private float cd = 0.0F;
   private final int totalCd = (Integer)CBCConfigs.SERVER.cannons.quickfiringBreechLoadingCooldown.get();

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
      this.cd = NetInfoGetter.requestAndGet(this.boundPosition());
   }

   private static int reflectGetCooldown(BlockEntity blockEntity) {
      try {
         Class<?> clazz = blockEntity.getClass();
         Field field = clazz.getDeclaredField("loadingCooldown");
         field.setAccessible(true);
         return (Integer)field.get(blockEntity);
      } catch (Exception var3) {
         return 0;
      }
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
      return (int)(MathUtils.clamp((double)this.cd, 1.0) * 100.0);
   }
}
