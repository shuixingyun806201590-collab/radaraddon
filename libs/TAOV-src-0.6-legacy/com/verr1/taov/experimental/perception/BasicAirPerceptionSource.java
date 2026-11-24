package com.verr1.taov.experimental.perception;

import com.verr1.taov.experimental.AiAirBlockEntity;
import com.verr1.taov.experimental.decide.config.AirConfigScope;
import com.verr1.taov.experimental.perception.avoidance.AirCollisionAvoidancePerceptor;
import com.verr1.taov.experimental.sense.AirSenseFrame;
import java.util.List;

public class BasicAirPerceptionSource implements AirPerceptionSource {
   private final AirCollisionAvoidancePerceptor avoidancePerceptor = new AirCollisionAvoidancePerceptor();

   @Override
   public AirPerceptionFrame sample(AiAirBlockEntity entity, AirSenseFrame sense) {
      return new AirPerceptionFrame(this.avoidancePerceptor.sample(entity, sense));
   }

   @Override
   public List<AirConfigScope> configScopes() {
      return List.of(new AirConfigScope("perception.avoidance", this.avoidancePerceptor));
   }
}
