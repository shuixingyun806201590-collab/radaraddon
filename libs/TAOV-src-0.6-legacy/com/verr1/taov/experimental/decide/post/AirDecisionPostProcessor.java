package com.verr1.taov.experimental.decide.post;

import com.verr1.taov.experimental.AiAirBlockEntity;
import com.verr1.taov.experimental.decide.AirDecisionRuntime;
import com.verr1.taov.experimental.decide.config.AirConfigScopeProvider;

public interface AirDecisionPostProcessor extends AirConfigScopeProvider {
   void apply(AirDecisionRuntime var1, AiAirBlockEntity var2);
}
