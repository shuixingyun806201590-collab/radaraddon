package com.verr1.taov.experimental.sense;

import com.verr1.taov.experimental.AiAirBlockEntity;
import com.verr1.taov.foundation.ai.context.air.IAirParamsContext;
import org.joml.Vector3d;

public class BasicAirSenseSource implements AirSenseSource {
   @Override
   public AirSenseFrame sample(AiAirBlockEntity entity) {
      if (entity == null) {
         return AirSenseFrame.empty();
      } else {
         long gameTick = entity.m_58904_() == null ? 0L : entity.m_58904_().m_46467_();
         Vector3d position = new Vector3d(entity.position());
         Vector3d velocity = new Vector3d(entity.velocity());
         Vector3d front = new Vector3d(entity.front());
         double speed = velocity.length();
         double idealSpeed = entity.controlParams().map(IAirParamsContext::idealSpeed).orElse(speed);
         return new AirSenseFrame(gameTick, position, velocity, front, entity.height(), speed, idealSpeed);
      }
   }
}
