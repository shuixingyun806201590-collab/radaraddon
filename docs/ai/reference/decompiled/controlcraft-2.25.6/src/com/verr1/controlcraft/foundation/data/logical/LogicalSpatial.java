package com.verr1.controlcraft.foundation.data.logical;

import com.verr1.controlcraft.ControlCraftServer;
import com.verr1.controlcraft.foundation.api.ISpatialTarget;
import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import com.verr1.controlcraft.foundation.data.control.SpatialSchedule;
import com.verr1.controlcraft.utils.VSGetterUtils;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import org.joml.Quaterniondc;
import org.joml.Vector3dc;

public record LogicalSpatial(
   WorldBlockPos worldBlockPos,
   Direction align,
   Direction forward,
   long shipID,
   String dimensionID,
   boolean shouldDrive,
   boolean isStatic,
   long protocol,
   SpatialSchedule schedule
) implements ISpatialTarget {
   @Nullable
   @Override
   public ServerLevel level() {
      return Optional.ofNullable(ControlCraftServer.INSTANCE).map(this.worldBlockPos::level).orElse(null);
   }

   @Override
   public BlockPos pos() {
      return this.worldBlockPos.pos();
   }

   @Override
   public WorldBlockPos levelPos() {
      return this.worldBlockPos;
   }

   @Override
   public Quaterniondc qBase() {
      return VSGetterUtils.getQuaternion(this.levelPos());
   }

   @Override
   public Vector3dc vPos() {
      return VSGetterUtils.getAbsolutePosition(this.levelPos());
   }

   @Override
   public int hashCode() {
      return this.worldBlockPos.hashCode();
   }

   @Override
   public boolean equals(Object o) {
      return o instanceof LogicalSpatial so ? this.worldBlockPos.equals(so.worldBlockPos) : false;
   }
}
