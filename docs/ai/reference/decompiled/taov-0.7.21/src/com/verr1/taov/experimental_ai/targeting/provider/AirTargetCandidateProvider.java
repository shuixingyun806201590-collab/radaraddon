package com.verr1.taov.experimental_ai.targeting.provider;

import com.verr1.taov.experimental_ai.AiAirBlockEntity;
import com.verr1.taov.experimental_ai.perception.AirPerception;
import com.verr1.taov.experimental_ai.sense.AirSenseFrame;
import com.verr1.taov.experimental_ai.targeting.model.AirTargetCandidate;
import java.util.List;

public interface AirTargetCandidateProvider {
   AirTargetCandidateProvider NONE = (entity, sense, perception) -> List.of();

   List<AirTargetCandidate> candidates(AiAirBlockEntity var1, AirSenseFrame var2, AirPerception var3);
}
