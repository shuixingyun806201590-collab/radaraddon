package com.verr1.controlcraft.foundation.api;

import com.simibubi.create.content.kinetics.transmission.sequencer.SequencedGearshiftBlockEntity.SequenceContext;
import org.jetbrains.annotations.Nullable;

public interface IKineticPeripheral {
   void onSpeedChanged(IKineticPeripheral.KineticContext var1);

   public static record KineticContext(float current, float prev, @Nullable SequenceContext context) {
   }
}
