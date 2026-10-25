package com.verr1.taov.experimental_ai.navigation.intent.api;

public interface IAirIntent {
   default String typeId() {
      return this.getClass().getSimpleName();
   }

   default String intentKey() {
      return this.typeId();
   }

   default String debugSummary(AirIntentState currentState) {
      return this.typeId();
   }

   default void onEnter(AirIntentContext context, AirIntentExtraContext extraContext, AirIntentServices services, AirIntentState initialState) {
   }

   default void onExit(AirIntentContext context, AirIntentExtraContext extraContext, AirIntentServices services, AirIntentState state) {
   }

   AirIntentState createState(AirIntentContext var1, AirIntentExtraContext var2, AirIntentServices var3);

   AirIntentSolution solveTick(AirIntentContext var1, AirIntentExtraContext var2, AirIntentServices var3, AirIntentState var4);
}
