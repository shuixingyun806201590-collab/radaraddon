package com.verr1.taov.foundation.client.api;

import com.verr1.controlcraft.foundation.BlockEntityGetter;
import com.verr1.taov.foundation.ai.numeric.Ballistics;
import com.verr1.taov.mixinduck.ICannonAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.core.Direction.AxisDirection;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.Ship;
import org.valkyrienskies.mod.common.VSGameUtilsKt;

public interface ILocalAimProvider {
   Vector3dc getAimLocal();

   default Vector3dc getAimLocal(float partialTick) {
      return this.getAimLocal();
   }

   Vector3dc getLocalOffset();

   @Nullable
   static ILocalAimProvider cannonMount(Level world, final BlockPos position) {
      final ICannonAccess access = (ICannonAccess)BlockEntityGetter.getLevelBlockEntityAt(world, position, ICannonAccess.class).orElse(null);
      if (access == null) {
         return null;
      } else {
         final Ship ship = VSGameUtilsKt.getShipManagingPos(world, position);
         Direction dir = access.taov$getInitialDirection();
         final Direction fac = access.taovmod$facing();
         boolean flag = dir.m_122421_() == AxisDirection.POSITIVE == (dir.m_122434_() == Axis.X);
         final float sgn = -1.0F;
         return new ILocalAimProvider() {
            @Override
            public Vector3dc getAimLocal() {
               return Ballistics.toView(Math.toRadians((double)(sgn * access.taov$getYaw())), Math.toRadians((double)access.taov$getPitch()));
            }

            @Override
            public Vector3dc getAimLocal(float partialTick) {
               double yaw = Math.toRadians((double)(sgn * (access.taov$getPrevYaw() + (access.taov$getYaw() - access.taov$getPrevYaw()) * partialTick)));
               double pitch = Math.toRadians((double)(access.taov$getPrevPitch() + (access.taov$getPitch() - access.taov$getPrevPitch()) * partialTick));
               return Ballistics.toView(yaw, pitch);
            }

            @Override
            public Vector3dc getLocalOffset() {
               if (ship == null) {
                  return new Vector3d();
               } else {
                  BlockPos shoot = position.m_5484_(fac, -2);
                  return new Vector3d((double)shoot.m_123341_(), (double)shoot.m_123342_(), (double)shoot.m_123343_())
                     .sub(ship.getTransform().getPositionInShip());
               }
            }
         };
      }
   }

   @NotNull
   static ILocalAimProvider fixed(final Vector3dc localOffset, final Vector3dc localAim) {
      return new ILocalAimProvider() {
         @Override
         public Vector3dc getAimLocal() {
            return localAim;
         }

         @Override
         public Vector3dc getLocalOffset() {
            return localOffset;
         }
      };
   }
}
