package com.verr1.controlcraft.foundation.data.logical;

import com.verr1.controlcraft.ControlCraftServer;
import com.verr1.controlcraft.foundation.api.ISpatialTarget;
import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.controlcraft.utils.VSGetterUtils;
import com.verr1.controlcraft.utils.VSMathUtils;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3d;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public record LogicalActorSpatial(
   WorldBlockPos worldBlockPos,
   Direction align,
   Direction forward,
   long shipID,
   String dimensionID,
   long protocol,
   BlockPos orignialBlockPos,
   UnaryOperator<Vec3> rotation,
   Vec3 position
) implements ISpatialTarget {
   @Override
   public ServerLevel level() {
      return Optional.ofNullable(ControlCraftServer.INSTANCE).map(this.worldBlockPos::level).orElse(null);
   }

   @Override
   public BlockPos pos() {
      return this.worldBlockPos.pos();
   }

   @Override
   public boolean isStatic() {
      return true;
   }

   @Override
   public Quaterniondc qBase() {
      Quaterniondc q_ship = VSGetterUtils.getQuaternion(this.worldBlockPos());
      Function<Vector3dc, Vector3dc> wrapper = v -> ValkyrienSkies.set(new Vector3d(), this.rotation.apply(new Vec3(v.x(), v.y(), v.z())));
      Vector3dc rx = wrapper.apply(new Vector3d(1.0, 0.0, 0.0));
      Vector3dc ry = wrapper.apply(new Vector3d(0.0, 1.0, 0.0));
      Vector3dc rz = wrapper.apply(new Vector3d(0.0, 0.0, 1.0));
      Matrix3d a2s = new Matrix3d().setColumn(0, rx).setColumn(1, ry).setColumn(2, rz);
      Quaterniondc q_extra = VSMathUtils.m2q(a2s.transpose());
      return q_extra.mul(q_ship, new Quaterniond());
   }

   @Override
   public Vector3dc vPos() {
      Vector3dc p_sc = ValkyrienSkies.set(new Vector3d(), this.position);
      return (Vector3dc)VSGetterUtils.getLoadedServerShip(this.worldBlockPos())
         .map(ship -> ship.getTransform().getShipToWorld().transformPosition(p_sc, new Vector3d()))
         .orElse(new Vector3d(p_sc));
   }

   @Override
   public boolean equals(Object o) {
      if (this == o) {
         return true;
      } else {
         return o instanceof LogicalActorSpatial that ? Objects.equals(this.orignialBlockPos, that.orignialBlockPos) : false;
      }
   }

   @Override
   public int hashCode() {
      return Objects.hashCode(this.orignialBlockPos);
   }
}
