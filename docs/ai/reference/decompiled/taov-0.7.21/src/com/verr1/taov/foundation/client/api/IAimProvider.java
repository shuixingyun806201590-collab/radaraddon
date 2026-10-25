package com.verr1.taov.foundation.client.api;

import com.verr1.taov.foundation.client.ClientShipTracker;
import com.verr1.taov.util.TaovMinecraftUtils;
import net.minecraft.core.Direction;
import org.joml.Quaterniondc;
import org.joml.Vector3dc;

public interface IAimProvider {
   Vector3dc getVelocity();

   Vector3dc getPosition();

   Quaterniondc getRotation();

   Vector3dc getAngularVelocity();

   Vector3dc getAimLocal();

   default Vector3dc getAimLocal(float partialTick) {
      return this.getAimLocal();
   }

   Vector3dc getOffsetLocal();

   boolean isValid();

   static IAimProvider shipWithAim(final ILocalAimProvider localAim, final ClientShipTracker ship) {
      return new IAimProvider() {
         @Override
         public Vector3dc getVelocity() {
            return ship.getVelocity();
         }

         @Override
         public Vector3dc getPosition() {
            return ship.getRenderTransform().getPositionInWorld();
         }

         @Override
         public Quaterniondc getRotation() {
            return ship.getRenderTransform().getShipToWorldRotation();
         }

         @Override
         public Vector3dc getAngularVelocity() {
            return ship.getOmega();
         }

         @Override
         public Vector3dc getAimLocal() {
            return localAim.getAimLocal();
         }

         @Override
         public Vector3dc getAimLocal(float partialTick) {
            return localAim.getAimLocal(partialTick);
         }

         @Override
         public Vector3dc getOffsetLocal() {
            return localAim.getLocalOffset();
         }

         @Override
         public boolean isValid() {
            return ship.isPresent();
         }
      };
   }

   static IAimProvider shipWithOffset(Vector3dc localOffset, Direction tossDirection, ClientShipTracker ship) {
      return shipWithAim(ILocalAimProvider.fixed(localOffset, TaovMinecraftUtils.toJOML(tossDirection)), ship);
   }
}
