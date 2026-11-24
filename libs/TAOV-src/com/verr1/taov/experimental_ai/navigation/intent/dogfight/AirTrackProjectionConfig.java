package com.verr1.taov.experimental_ai.navigation.intent.dogfight;

public record AirTrackProjectionConfig(double searchBackSeconds, double searchAheadSeconds, int coarseSamples, int newtonIterations) {
   public AirTrackProjectionConfig(double searchBackSeconds, double searchAheadSeconds, int coarseSamples, int newtonIterations) {
      searchBackSeconds = Math.max(0.0, searchBackSeconds);
      searchAheadSeconds = Math.max(0.05, searchAheadSeconds);
      coarseSamples = Math.max(4, coarseSamples);
      newtonIterations = Math.max(0, newtonIterations);
      this.searchBackSeconds = searchBackSeconds;
      this.searchAheadSeconds = searchAheadSeconds;
      this.coarseSamples = coarseSamples;
      this.newtonIterations = newtonIterations;
   }

   public static AirTrackProjectionConfig defaults() {
      return new AirTrackProjectionConfig(0.15, 0.8, 12, 4);
   }
}
