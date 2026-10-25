package com.verr1.taov.foundation.ai.pathing.dwa;

import java.util.Comparator;
import java.util.List;
import java.util.function.Function;
import org.joml.Vector3dc;
import org.joml.Vector3i;

public record DwaPredictLineResult(List<Vector3i> points, Vector3dc startDirection, Vector3dc endDirection, Vector3dc startPosition, Vector3dc endPosition)
   implements IDwaResult {
   @Override
   public int min(Function<Vector3i, Integer> depthProvider) {
      return this.points.stream().map(depthProvider).min(Comparator.naturalOrder()).orElse(0);
   }
}
