package com.verr1.taov.foundation.client.info_display;

import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.taov.foundation.client.info_display.info_getter.NetInfoGetter;
import java.awt.Color;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import rbasamoyai.createbigcannons.cannon_control.fixed_cannon_mount.FixedCannonMountBlockEntity;
import rbasamoyai.createbigcannons.config.CBCConfigs;
import rbasamoyai.createbigcannons.index.CBCBlocks;

public class FixCannonMountGuiObject extends GridGuiObject<FixedCannonMountBlockEntity> {
   private float cd = NetInfoGetter.requestAndGet(this.boundPosition());
   private final int totalCd = (Integer)CBCConfigs.SERVER.cannons.quickfiringBreechLoadingCooldown.get();

   public FixCannonMountGuiObject(FixedCannonMountBlockEntity be) {
      this(be.m_58899_());
   }

   public FixCannonMountGuiObject(BlockPos pos) {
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

   protected float numberProgress(@Nullable FixedCannonMountBlockEntity blockEntity) {
      return -1.0F;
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
   protected Class<FixedCannonMountBlockEntity> clazz() {
      return FixedCannonMountBlockEntity.class;
   }

   protected int barProgress(@Nullable FixedCannonMountBlockEntity blockEntity) {
      return (int)(MathUtils.clamp((double)this.cd, 1.0) * 100.0);
   }
}
