package com.verr1.taov.blocks.rocket_rack.hispeed_rocket;

import rbasamoyai.createbigcannons.munitions.config.components.BallisticPropertiesComponent;

public record HiSpeedRocketProperty(BallisticPropertiesComponent ballistic, int thrustTime, float accel, float explosion) {
}
