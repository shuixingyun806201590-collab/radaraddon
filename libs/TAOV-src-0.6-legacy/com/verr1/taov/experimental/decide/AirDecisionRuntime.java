package com.verr1.taov.experimental.decide;

import com.verr1.taov.experimental.act.AirCommandBuffer;
import com.verr1.taov.experimental.perception.AirPerceptionFrame;
import com.verr1.taov.experimental.sense.AirSenseFrame;

public class AirDecisionRuntime {
   private final AirCommandBuffer commands = new AirCommandBuffer();
   private AirSenseFrame sense = AirSenseFrame.empty();
   private AirPerceptionFrame perception = AirPerceptionFrame.empty();

   public void beginTick(AirSenseFrame sense) {
      this.beginTick(sense, AirPerceptionFrame.empty());
   }

   public void beginTick(AirSenseFrame sense, AirPerceptionFrame perception) {
      this.sense = sense == null ? AirSenseFrame.empty() : sense;
      this.perception = perception == null ? AirPerceptionFrame.empty() : perception;
      this.commands.clear();
   }

   public AirSenseFrame sense() {
      return this.sense;
   }

   public AirPerceptionFrame perception() {
      return this.perception;
   }

   public AirCommandBuffer commands() {
      return this.commands;
   }
}
