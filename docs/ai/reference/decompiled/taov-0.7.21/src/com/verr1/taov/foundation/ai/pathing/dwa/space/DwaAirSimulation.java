package com.verr1.taov.foundation.ai.pathing.dwa.space;

import com.verr1.taov.foundation.ai.context.air.AirController;
import com.verr1.taov.foundation.ai.context.air.IAirParamsContext;
import com.verr1.taov.foundation.vs.IPhysObject;
import com.verr1.taov.foundation.vs.attachments.AIAirForceInducer;
import com.verr1.taov.foundation.vs.contexts.LogicalAir;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import org.joml.Quaterniondc;
import org.joml.Vector3dc;

public class DwaAirSimulation {
   private final DwaSimulationBody body;
   private final AirController medianState;
   private final IAirParamsContext params;
   private double ts = 0.016666666666666666;

   DwaAirSimulation(DwaSimulationBody body, AirController medianState, IAirParamsContext params) {
      this.body = body;
      this.medianState = medianState;
      this.params = params;
   }

   public static DwaAirSimulation startWith(
      double mass,
      double inertia,
      Quaterniondc rotation,
      Vector3dc position,
      Vector3dc velocity,
      Vector3dc angularVelocity,
      AirController medianState,
      IAirParamsContext params
   ) {
      return new DwaAirSimulation(
         new DwaSimulationBody(mass, inertia, rotation, position, velocity, angularVelocity), new AirController(medianState, params), params
      );
   }

   public DwaAirSimulation withTs(double ts) {
      this.ts = ts;
      return this;
   }

   private void runTick(double ts) {
      LogicalAir input = new LogicalAir(this.medianState, null, this.params, false);
      AIAirForceInducer.aiAirControlLinear(this.body, input);
      this.body.runTick(60.0, 20);
   }

   public DwaAirSimulation andThen(BiFunction<Double, IPhysObject, Vector3dc> input, BiConsumer<Double, IPhysObject> tickTask, double totalTime) {
      double t = 0.0;

      while (t < totalTime) {
         this.medianState.overrideTargetDirection(input.apply(t, this.body));
         this.runTick(this.ts);
         tickTask.accept(t, this.body);
         t += this.ts;
      }

      return this;
   }
}
