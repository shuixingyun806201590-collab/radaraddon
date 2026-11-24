package com.verr1.taov.blocks.rocket_rack.tau;

import rbasamoyai.createbigcannons.munitions.config.components.BallisticPropertiesComponent;

public record TauProperty(BallisticPropertiesComponent ballistic, int thrustTime, float maxPivot, float steadyVel, int lifeTime, float explosion) {
}
