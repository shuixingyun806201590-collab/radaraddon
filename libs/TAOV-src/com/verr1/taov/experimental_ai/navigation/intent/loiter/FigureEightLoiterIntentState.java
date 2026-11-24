package com.verr1.taov.experimental_ai.navigation.intent.loiter;

import com.verr1.taov.experimental_ai.navigation.intent.api.AirIntentState;
import com.verr1.taov.experimental_ai.navigation.service.AirServiceSlot;

public record FigureEightLoiterIntentState(AirServiceSlot waitingSlot, AirServiceSlot terrainSlot, AirServiceSlot avoidanceSlot, AirServiceSlot projectileSlot)
   implements AirIntentState {
}
