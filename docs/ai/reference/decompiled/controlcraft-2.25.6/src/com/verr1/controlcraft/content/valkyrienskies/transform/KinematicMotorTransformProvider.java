package com.verr1.controlcraft.content.valkyrienskies.transform;

import com.verr1.controlcraft.foundation.data.control.ImmutablePhysPose;
import com.verr1.controlcraft.foundation.vsapi.PhysPose;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.valkyrienskies.core.api.ships.ServerShip;
import org.valkyrienskies.core.api.ships.ServerShipTransformProvider;
import org.valkyrienskies.core.api.ships.ServerShipTransformProvider.NextTransformAndVelocityData;
import org.valkyrienskies.core.api.ships.properties.ShipTransform;
import org.valkyrienskies.core.impl.game.ships.ShipTransformImpl;

public class KinematicMotorTransformProvider implements ServerShipTransformProvider {
   private PhysPose targetPose = ImmutablePhysPose.EMPTY;
   private int live = 10;
   private final int MAX_LIVE = 10;
   private long id = -1L;

   public void set(@NotNull PhysPose pose) {
      this.targetPose = pose;
      this.setAlive();
   }

   public KinematicMotorTransformProvider withID(long id) {
      this.id = id;
      return this;
   }

   public static KinematicMotorTransformProvider replaceOrCreate(ServerShip ship) {
      ship.setEnableKinematicVelocity(true);
      ship.setStatic(true);
      if (ship.getTransformProvider() instanceof KinematicMotorTransformProvider) {
         return (KinematicMotorTransformProvider)ship.getTransformProvider();
      } else {
         KinematicMotorTransformProvider prov = new KinematicMotorTransformProvider().withID(ship.getId());
         ship.setTransformProvider(prov);
         return prov;
      }
   }

   private void setAlive() {
      this.live = 10;
   }

   private void tickLive() {
      if (this.live > 0) {
         this.live--;
      }
   }

   private boolean isAlive() {
      return this.live > 0;
   }

   @Nullable
   public NextTransformAndVelocityData provideNextTransformAndVelocity(@NotNull ShipTransform prevTickTransform, @NotNull ShipTransform thisTickTransform) {
      this.tickLive();
      return !this.isAlive()
         ? null
         : new NextTransformAndVelocityData(
            new ShipTransformImpl(
               this.targetPose.getPos(), thisTickTransform.getPositionInShip(), this.targetPose.getRot(), thisTickTransform.getShipToWorldScaling()
            ),
            new Vector3d(),
            new Vector3d()
         );
   }
}
