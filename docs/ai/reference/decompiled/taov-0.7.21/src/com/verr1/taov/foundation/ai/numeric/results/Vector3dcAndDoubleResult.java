package com.verr1.taov.foundation.ai.numeric.results;

import org.jetbrains.annotations.NotNull;
import org.joml.Vector3dc;

public record Vector3dcAndDoubleResult(Vector3dc vector, double value, String status) {
   @NotNull
   @Override
   public String toString() {
      return "[v: " + this.vector + ", num: " + this.value + ", status: " + this.status + "]";
   }
}
