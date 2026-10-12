package com.yourname.radaraddon.flight;

import java.util.List;
import java.util.Objects;

/** Build once at spawn/load, never from live block entities on a flight substep. */
public record FlightAssemblyInput(List<FlightAssemblyModule> modules,FlightAssemblyEngine engine) {
    public FlightAssemblyInput {
        modules=List.copyOf(Objects.requireNonNull(modules));
        if(modules.isEmpty()||modules.size()>64)throw new IllegalArgumentException("Assembly size");
    }
}
