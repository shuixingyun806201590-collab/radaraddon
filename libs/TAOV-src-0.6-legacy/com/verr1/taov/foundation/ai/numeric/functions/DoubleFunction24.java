package com.verr1.taov.foundation.ai.numeric.functions;

@FunctionalInterface
public interface DoubleFunction24 extends DoubleFunction2N {
   @Override
   default int size() {
      return 4;
   }
}
