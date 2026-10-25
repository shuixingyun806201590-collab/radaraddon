package com.verr1.controlcraft.foundation.cimulink.core.api;

import java.util.function.Supplier;
import org.jetbrains.annotations.Contract;

public interface StateFactory<S> extends Supplier<S> {
   @Contract("-> new")
   @Override
   S get();
}
