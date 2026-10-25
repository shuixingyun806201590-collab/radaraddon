package com.verr1.taov.experimental_ai.targeting.policy;

import com.verr1.taov.experimental_ai.AiAirBlockEntity;
import com.verr1.taov.experimental_ai.perception.AirPerception;
import com.verr1.taov.experimental_ai.sense.AirSenseFrame;
import com.verr1.taov.experimental_ai.targeting.model.AirTargetCandidate;

public interface AirTargetThreatPolicy {
   double scoreThreat(AirTargetCandidate var1, AirTargetCandidate var2, AiAirBlockEntity var3, AirSenseFrame var4, AirPerception var5);
}
