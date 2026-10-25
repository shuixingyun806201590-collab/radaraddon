package com.verr1.taov.foundation.ai.context.naval.v1;

import com.verr1.taov.foundation.ai.context.IWorldContext;
import org.joml.Vector3dc;

public interface INavalContext extends IWorldContext {
   Long shipId();

   Vector3dc position();

   Vector3dc left();

   Vector3dc velocity();

   Vector3dc omega();

   Vector3dc forward();

   double cruiseMaxVelocity();

   double cruiseCommonRadius();

   double cruiseMinRadius();
}
