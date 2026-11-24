package com.verr1.taov.experimental_ai.act;

import com.verr1.taov.foundation.ai.context.air.IAirControlContext;

public interface AirActuator {
   void apply(AirCommandBuffer var1, IAirControlContext var2);
}
