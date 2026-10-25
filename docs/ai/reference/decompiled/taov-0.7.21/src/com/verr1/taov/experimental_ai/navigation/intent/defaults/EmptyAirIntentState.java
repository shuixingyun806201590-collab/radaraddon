package com.verr1.taov.experimental_ai.navigation.intent.defaults;

import com.verr1.taov.experimental_ai.navigation.intent.api.AirIntentState;

public final class EmptyAirIntentState implements AirIntentState {
   public static final EmptyAirIntentState INSTANCE = new EmptyAirIntentState();

   private EmptyAirIntentState() {
   }
}
