package com.verr1.taov.experimental_ai.debug;

import java.util.Objects;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public final class AirDebugValueComparators {
   public static final AirDebugValueComparator EXACT = Objects::equals;

   private AirDebugValueComparators() {
   }

   public static AirDebugValueComparator doubleWithin(double epsilon) {
      double tolerance = Math.max(0.0, epsilon);
      return (previous, current) -> {
         if (previous instanceof Number previousNumber && current instanceof Number currentNumber) {
            return Math.abs(previousNumber.doubleValue() - currentNumber.doubleValue()) <= tolerance;
         }

         return Objects.equals(previous, current);
      };
   }

   public static AirDebugValueComparator vectorWithin(double epsilon) {
      double tolerance = Math.max(0.0, epsilon);
      return (previous, current) -> {
         if (previous instanceof Vector3dc previousVector && current instanceof Vector3dc currentVector) {
            return new Vector3d(previousVector).distance(currentVector) <= tolerance;
         }

         return Objects.equals(previous, current);
      };
   }

   public static AirDebugValueComparator alwaysDifferent() {
      return (previous, current) -> false;
   }

   public static AirDebugValueComparator nullableExact() {
      return AirDebugValueComparators::sameNullableExact;
   }

   private static boolean sameNullableExact(@Nullable Object previous, @Nullable Object current) {
      return Objects.equals(previous, current);
   }
}
