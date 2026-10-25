package com.verr1.taov.misc.explosion;

import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.taov.foundation.vs.attachments.AIManagerForceInducer;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4d;
import org.joml.Matrix4dc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.ServerShip;
import org.valkyrienskies.core.api.ships.Ship;
import org.valkyrienskies.mod.common.VSGameUtilsKt;

public class WorldWithExplosionQuery implements ExplosionQuery {
   private static final double MAX_RAY_DISTANCE_FACTOR = 1.7333332562962998;
   private final BlockGetter blockGetter;
   private final List<WorldWithExplosionQuery.Transform> ships = new ArrayList<>();

   public WorldWithExplosionQuery(Level level, Vector3dc position, double radius) {
      double queryRadius = radius * 1.7333332562962998 + 1.0;
      AABB aabb = new AABB(0.0, 0.0, 0.0, 0.0, 0.0, 0.0).m_82383_(ValkyrienSkies.toMinecraft(position)).m_82400_(queryRadius);
      this.ships.add(new WorldWithExplosionQuery.Transform(new Matrix4d(), 1.0));
      VSGameUtilsKt.getShipsIntersecting(level, aabb).forEach(s -> this.ships.add(new WorldWithExplosionQuery.Transform(s.getWorldToShip(), getNerf(s))));
      this.blockGetter = level;
      this.setPosition(position.x(), position.y(), position.z());
   }

   private static double getNerf(Ship ship) {
      return ship instanceof ServerShip ss ? AIManagerForceInducer.getOrCreate(ss).explosionResistanceNerf() : 1.0;
   }

   public void setDirection(double x, double y, double z) {
      this.ships.forEach(s -> s.setDirection(x, y, z));
   }

   public void setPosition(double x, double y, double z) {
      this.ships.forEach(s -> s.setCenter(x, y, z));
   }

   public List<ExplosionQueryResult> get(double distance, int limit) {
      Vector3d dest = new Vector3d();
      return this.ships.stream().map(s -> {
         Vector3dc v = s.get(distance, dest);
         BlockPos originalPos = BlockPos.m_274561_(v.x(), v.y(), v.z());
         BlockState state = this.blockGetter.m_8055_(originalPos);
         FluidState fluidState = this.blockGetter.m_6425_(originalPos);
         double nerf = s.nerf;
         return new ExplosionQueryResult(state, fluidState, originalPos, nerf);
      }).limit((long)limit).toList();
   }

   @Override
   public List<ExplosionQueryResult> get(Vec3 worldPosition, int limit) {
      Vector3d dest = new Vector3d();
      Vector3dc wp = ValkyrienSkies.toJOML(worldPosition);
      return this.ships.stream().map(s -> {
         Vector3dc v = s.get(wp, dest);
         BlockPos originalPos = BlockPos.m_274561_(v.x(), v.y(), v.z());
         BlockState state = this.blockGetter.m_8055_(originalPos);
         FluidState fluidState = this.blockGetter.m_6425_(originalPos);
         double nerf = s.nerf;
         return new ExplosionQueryResult(state, fluidState, originalPos, nerf);
      }).limit((long)limit).toList();
   }

   private static class Transform {
      private final Vector3d convertedDirection = new Vector3d();
      private final Vector3d convertedCenter = new Vector3d();
      private final double nerf;
      private final Matrix4dc w2s;

      public Transform(Matrix4dc w2s, double nerf) {
         this.w2s = w2s;
         this.nerf = nerf;
      }

      public void setCenter(double x, double y, double z) {
         this.w2s.transformPosition(x, y, z, this.convertedCenter);
      }

      public void setDirection(double x, double y, double z) {
         this.w2s.transformDirection(x, y, z, this.convertedDirection);
      }

      public Vector3dc get(Vector3dc worldPosition, Vector3d dest) {
         return this.w2s.transformPosition(dest.set(worldPosition));
      }

      public Vector3dc get(double dist, Vector3d dest) {
         dest.set(this.convertedDirection).mul(dist).add(this.convertedCenter);
         return dest;
      }
   }
}
