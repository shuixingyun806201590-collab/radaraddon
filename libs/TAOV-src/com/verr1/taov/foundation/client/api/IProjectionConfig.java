package com.verr1.taov.foundation.client.api;

@FunctionalInterface
public interface IProjectionConfig {
   IProjectionConfig.Strategy getStrategy();

   public static enum Strategy {
      CLAMP,
      NEGLECT;
   }
}
