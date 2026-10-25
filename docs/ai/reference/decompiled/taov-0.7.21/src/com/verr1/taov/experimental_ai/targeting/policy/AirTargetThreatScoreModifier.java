package com.verr1.taov.experimental_ai.targeting.policy;

import com.verr1.taov.experimental_ai.AiAirBlockEntity;
import com.verr1.taov.experimental_ai.perception.AirPerception;
import com.verr1.taov.experimental_ai.sense.AirSenseFrame;
import com.verr1.taov.experimental_ai.targeting.model.AirTargetCandidate;

@FunctionalInterface
public interface AirTargetThreatScoreModifier {
   AirTargetThreatScoreModifier IDENTITY = (baseScore, candidate, currentThreat, entity, sense, perception) -> baseScore;

   double modify(double var1, AirTargetCandidate var3, AirTargetCandidate var4, AiAirBlockEntity var5, AirSenseFrame var6, AirPerception var7);
}
