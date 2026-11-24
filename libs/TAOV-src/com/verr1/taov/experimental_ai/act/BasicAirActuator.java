package com.verr1.taov.experimental_ai.act;

import com.verr1.taov.foundation.ai.context.air.IAirControlContext;

public class BasicAirActuator implements AirActuator {
   @Override
   public void apply(AirCommandBuffer commands, IAirControlContext control) {
      if (commands != null && control != null) {
         if (commands.manual() != null) {
            control.setManual(commands.manual());
         }

         if (commands.targetDirection() != null) {
            control.overrideTargetDirection(commands.targetDirection());
         }

         if (commands.speed() != null) {
            control.setSpeed(commands.speed());
         }

         if (commands.yawOmega() != null) {
            control.yawManual(commands.yawOmega());
         }

         if (commands.pitchOmega() != null) {
            control.pitchManual(commands.pitchOmega());
         }

         if (commands.rollOmega() != null) {
            control.rollManual(commands.rollOmega());
         }
      }
   }
}
