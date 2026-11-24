package com.verr1.taov.experimental_ai.navigation.intent.api;

import com.verr1.taov.experimental_ai.AiAirBlockEntity;
import com.verr1.taov.experimental_ai.perception.AirPerception;
import com.verr1.taov.experimental_ai.sense.AirSenseFrame;
import com.verr1.taov.experimental_ai.targeting.model.AirTargetFrame;
import org.jetbrains.annotations.NotNull;

public record AirIntentContext(@NotNull AiAirBlockEntity entity, @NotNull AirSenseFrame sense, @NotNull AirTargetFrame target, @NotNull AirPerception perception) {
}
