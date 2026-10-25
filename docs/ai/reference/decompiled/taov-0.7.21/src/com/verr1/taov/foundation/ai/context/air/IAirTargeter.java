package com.verr1.taov.foundation.ai.context.air;

import com.verr1.taov.foundation.ai.context.INonNullAITarget;

public interface IAirTargeter {
   INonNullAITarget attackTarget();

   boolean isGroundTarget();

   boolean isSlowTarget();

   boolean isBigTarget();

   boolean isOnSea();
}
