package com.verr1.taov.experimental.decide.config;

public record AirConfigScope(String path, Object target) {
   public AirConfigScope(String path, Object target) {
      if (path == null || path.isBlank()) {
         throw new IllegalArgumentException("path can not be blank");
      } else if (target == null) {
         throw new IllegalArgumentException("target can not be null");
      } else {
         this.path = path;
         this.target = target;
      }
   }
}
