package com.verr1.taov.experimental_ai.navigation.intent.breakout;

import com.verr1.taov.experimental_ai.navigation.intent.api.AirIntentState;
import com.verr1.taov.experimental_ai.navigation.service.AirServiceSlot;

public record LocalBreakoutIntentState(AirServiceSlot terrainSlot, AirServiceSlot avoidanceSlot, AirServiceSlot projectileSlot, long startedTick)
   implements AirIntentState {
}
