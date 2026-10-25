package com.verr1.taov.foundation.vs.contexts;

import com.verr1.taov.foundation.ai.context.air.AirController;
import com.verr1.taov.foundation.ai.context.air.AirCrashEffect;
import com.verr1.taov.foundation.ai.context.air.IAirParamsContext;

public record LogicalAir(AirController context, AirCrashEffect crash, IAirParamsContext params, boolean shouldCrash) {
}
