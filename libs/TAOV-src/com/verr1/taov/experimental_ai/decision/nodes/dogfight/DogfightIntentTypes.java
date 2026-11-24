package com.verr1.taov.experimental_ai.decision.nodes.dogfight;

import com.verr1.taov.experimental_ai.navigation.intent.defense.DefensiveBreakIntent;

public final class DogfightIntentTypes {
   public static final String ATTACK = "DogfightAttackIntent";
   public static final String REPOSITION = "DogfightRepositionIntent";
   public static final String DEFENSE = DefensiveBreakIntent.class.getSimpleName();

   private DogfightIntentTypes() {
   }
}
