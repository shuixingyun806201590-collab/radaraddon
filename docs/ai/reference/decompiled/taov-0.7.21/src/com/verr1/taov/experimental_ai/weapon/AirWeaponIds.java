package com.verr1.taov.experimental_ai.weapon;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.NotNull;

public final class AirWeaponIds {
   private AirWeaponIds() {
   }

   @NotNull
   public static AirWeaponId fromBlockEntity(@NotNull BlockEntity blockEntity) {
      String dimension = blockEntity.m_58904_() == null ? "unknown" : blockEntity.m_58904_().m_46472_().m_135782_().toString();
      BlockPos pos = blockEntity.m_58899_();
      return new AirWeaponId(dimension + ":" + pos.m_123341_() + "," + pos.m_123342_() + "," + pos.m_123343_());
   }
}
