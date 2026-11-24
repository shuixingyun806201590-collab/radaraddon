package com.verr1.taov.foundation.ai.pathing.dwa;

import java.util.List;
import java.util.function.Function;
import org.joml.Vector3dc;
import org.joml.Vector3i;

public interface IDwaResult {
   int min(Function<Vector3i, Integer> var1);

   Vector3dc endDirection();

   Vector3dc endPosition();

   Vector3dc startDirection();

   Vector3dc startPosition();

   List<Vector3i> points();

   default boolean isEmpty() {
      return this.points().isEmpty();
   }
}
