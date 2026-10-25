package com.verr1.controlcraft.utils;

import com.verr1.controlcraft.config.BlockPropertyConfig;

public class InputChecker {
   public static double clampPIDInput(double value) {
      return BlockPropertyConfig._NO_NEGATIVE_PID_INPUT && value < 0.0 ? -value : value;
   }
}
