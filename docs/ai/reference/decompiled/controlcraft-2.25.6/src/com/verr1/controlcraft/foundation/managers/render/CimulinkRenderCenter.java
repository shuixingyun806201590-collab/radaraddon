package com.verr1.controlcraft.foundation.managers.render;

import com.verr1.controlcraft.content.links.CimulinkBlockEntity;
import com.verr1.controlcraft.content.links.CimulinkRenderer;
import com.verr1.controlcraft.foundation.BlockEntityGetter;
import com.verr1.controlcraft.foundation.data.links.ClientViewContext;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.jetbrains.annotations.NotNull;

@OnlyIn(Dist.CLIENT)
public class CimulinkRenderCenter {
   @Nullable
   public static ClientViewContext computeContext(@NotNull BlockPos cbePos, @NotNull Vec3 viewHitVec, @NotNull Level world) {
      CimulinkBlockEntity<?> cbe = BlockEntityGetter.getLevelBlockEntityAt(world, cbePos, CimulinkBlockEntity.class).orElse(null);
      return cbe == null ? null : ((CimulinkRenderer)cbe.renderer()).computeContext(viewHitVec, true);
   }

   @Nullable
   public static ClientViewContext computeContextUntransformed(@NotNull BlockPos cbePos, @NotNull Vec3 viewHitVec, @NotNull Level world) {
      CimulinkBlockEntity<?> cbe = BlockEntityGetter.getLevelBlockEntityAt(world, cbePos, CimulinkBlockEntity.class).orElse(null);
      return cbe == null ? null : ((CimulinkRenderer)cbe.renderer()).computeContext(viewHitVec, false);
   }

   @Nullable
   public static CimulinkBlockEntity<?> of(BlockPos clientPos) {
      return BlockEntityGetter.getLevelBlockEntityAt(Minecraft.m_91087_().f_91073_, clientPos, CimulinkBlockEntity.class).orElse(null);
   }

   public static record ComputeContext(int id, String portName, BlockPos pos, Vec3 portPos, double result, boolean isInput) {
   }
}
