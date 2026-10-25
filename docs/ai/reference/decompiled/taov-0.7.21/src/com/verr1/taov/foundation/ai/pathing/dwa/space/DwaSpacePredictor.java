package com.verr1.taov.foundation.ai.pathing.dwa.space;

import com.verr1.controlcraft.foundation.data.ShipPhysics;
import com.verr1.taov.foundation.ai.context.air.AirController;
import com.verr1.taov.foundation.ai.context.air.IAirParamsContext;
import com.verr1.taov.foundation.ai.pathing.dwa.DwaPredictLineResult;
import com.verr1.taov.foundation.ai.pathing.dwa.IDwaResult;
import com.verr1.taov.util.TaovAIUtils;
import java.util.ArrayList;
import java.util.List;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.joml.Vector3i;

public class DwaSpacePredictor {
   double mass;
   double inertia;
   Quaterniondc rotation;
   Vector3dc position;
   Vector3dc velocity;
   Vector3dc angularVelocity;
   AirController medianState;
   IAirParamsContext params;

   public DwaSpacePredictor(ShipPhysics physics, AirController medianState, IAirParamsContext params) {
      this(physics.mass(), physics.inertiaTensor().m00(), physics.quaternion(), physics.position(), physics.velocity(), physics.omega(), medianState, params);
   }

   public DwaSpacePredictor(
      double mass,
      double inertia,
      Quaterniondc rotation,
      Vector3dc position,
      Vector3dc velocity,
      Vector3dc angularVelocity,
      AirController medianState,
      IAirParamsContext params
   ) {
      this.mass = mass;
      this.inertia = inertia;
      this.rotation = rotation;
      this.position = position;
      this.velocity = velocity;
      this.angularVelocity = angularVelocity;
      this.medianState = medianState;
      this.params = params;
   }

   public IDwaResult predict(Vector3dc targetDirection, double frontalDist, double sideDist, double t_predict, double ts) {
      List<Vector3i> predictedPath = new ArrayList<>();
      Vector3d endDirection = new Vector3d();
      Vector3d endPosition = new Vector3d();
      DwaAirSimulation.startWith(this.mass, this.inertia, this.rotation, this.position, this.velocity, this.angularVelocity, this.medianState, this.params)
         .withTs(ts)
         .andThen(($, $$) -> targetDirection, ($, body) -> {
            Vector3dc position = body.getTransform().getPositionInWorld();
            Quaterniondc s2w = body.getTransform().getShipToWorldRotation();
            Vector3dc heading_sc = new Vector3d(0.0, 0.0, frontalDist);
            Vector3dc left_sc = new Vector3d(sideDist, 0.0, 0.0);
            Vector3dc head_sc = new Vector3d(heading_sc).add(left_sc);
            Vector3dc head_wc = s2w.transform(head_sc, new Vector3d()).add(position);
            Vector3i newV = TaovAIUtils.clampToBlock(head_wc);
            endDirection.set(s2w.transform(heading_sc, new Vector3d()));
            endPosition.set(position);
            if (predictedPath.isEmpty() || !newV.equals(predictedPath.get(predictedPath.size() - 1))) {
               predictedPath.add(newV);
            }
         }, t_predict);
      return new DwaPredictLineResult(predictedPath, endDirection, endDirection, this.position, endPosition);
   }
}
