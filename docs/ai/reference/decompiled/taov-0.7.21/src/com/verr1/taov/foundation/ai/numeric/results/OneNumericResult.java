package com.verr1.taov.foundation.ai.numeric.results;

import org.jetbrains.annotations.NotNull;

public record OneNumericResult(Double value, String status) implements Result<Double> {
   public static final String VALID = "valid";
   public static final String INVALID = "solved but invalid solution";
   public static final String INVALID_INPUT = "invalid input";
   public static final String UNSUPPORTED = "unsupported condition";
   public static final String NO_SOLUTION = "no solution";
   public static final String FAIL_TO_COVERAGE = "fail to coverage";

   @NotNull
   @Override
   public String toString() {
      return "[v:" + this.value + ", s:" + this.status + "]";
   }
}
