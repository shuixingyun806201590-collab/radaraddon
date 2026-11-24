package com.verr1.taov.experimental.perception;

import com.verr1.taov.experimental.AiAirBlockEntity;
import com.verr1.taov.experimental.decide.config.AirConfigScopeProvider;
import com.verr1.taov.experimental.sense.AirSenseFrame;

public interface AirPerceptionSource extends AirConfigScopeProvider {
   AirPerceptionFrame sample(AiAirBlockEntity var1, AirSenseFrame var2);
}
