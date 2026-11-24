package com.verr1.taov.experimental_ai.act;

import com.verr1.taov.experimental_ai.AiAirBlockEntity;
import com.verr1.taov.experimental_ai.navigation.runtime.AirNavigationFrame;
import com.verr1.taov.experimental_ai.perception.AirPerception;
import com.verr1.taov.experimental_ai.sense.AirSenseFrame;

public interface AirCommandPostProcessor {
   void apply(AiAirBlockEntity var1, AirSenseFrame var2, AirPerception var3, AirNavigationFrame var4, AirCommandBuffer var5);
}
