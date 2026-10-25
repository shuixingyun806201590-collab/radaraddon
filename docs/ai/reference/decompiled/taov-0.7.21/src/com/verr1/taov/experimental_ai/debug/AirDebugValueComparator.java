package com.verr1.taov.experimental_ai.debug;

import org.jetbrains.annotations.Nullable;

@FunctionalInterface
public interface AirDebugValueComparator {
   boolean same(@Nullable Object var1, @Nullable Object var2);
}
