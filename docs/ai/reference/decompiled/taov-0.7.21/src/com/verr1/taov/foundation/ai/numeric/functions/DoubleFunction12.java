package com.verr1.taov.foundation.ai.numeric.functions;

@FunctionalInterface
public interface DoubleFunction12 extends DoubleFunction1N {
   @Override
   default int size() {
      return 2;
   }
}
