package com.verr1.taov.foundation.ai.pathing.dwa;

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.function.Function;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.joml.Vector3i;

public class DwaCompositeResult implements IDwaResult {
   IDwaResult[] samples;

   public DwaCompositeResult(IDwaResult[] samples) {
      this.samples = samples;
   }

   public static DwaCompositeResult of(IDwaResult... results) {
      return new DwaCompositeResult(results);
   }

   @Override
   public int min(Function<Vector3i, Integer> depthProvider) {
      return Arrays.stream(this.samples).map(s -> s.min(depthProvider)).min(Comparator.naturalOrder()).orElse(0);
   }

   @Override
   public Vector3dc endDirection() {
      return (Vector3dc)Arrays.stream(this.samples)
         .map(IDwaResult::endDirection)
         .reduce((a, b) -> a.add(b, new Vector3d()))
         .map(v -> v.div((double)this.samples.length, new Vector3d()).normalize())
         .orElse(new Vector3d());
   }

   @Override
   public Vector3dc endPosition() {
      return (Vector3dc)Arrays.stream(this.samples)
         .map(IDwaResult::endPosition)
         .reduce((a, b) -> a.add(b, new Vector3d()))
         .map(v -> v.div((double)this.samples.length, new Vector3d()))
         .orElse(new Vector3d());
   }

   @Override
   public Vector3dc startDirection() {
      return (Vector3dc)Arrays.stream(this.samples)
         .map(IDwaResult::startDirection)
         .reduce((a, b) -> a.add(b, new Vector3d()))
         .map(v -> v.div((double)this.samples.length, new Vector3d()).normalize())
         .orElse(new Vector3d());
   }

   @Override
   public Vector3dc startPosition() {
      return (Vector3dc)Arrays.stream(this.samples)
         .map(IDwaResult::startPosition)
         .reduce((a, b) -> a.add(b, new Vector3d()))
         .map(v -> v.div((double)this.samples.length, new Vector3d()))
         .orElse(new Vector3d());
   }

   @Override
   public List<Vector3i> points() {
      return Arrays.stream(this.samples).flatMap(s -> s.points().stream()).toList();
   }

   @Override
   public boolean isEmpty() {
      return Arrays.stream(this.samples).allMatch(IDwaResult::isEmpty);
   }
}
