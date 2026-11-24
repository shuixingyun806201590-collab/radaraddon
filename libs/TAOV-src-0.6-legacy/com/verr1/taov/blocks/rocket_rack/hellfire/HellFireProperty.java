package com.verr1.taov.blocks.rocket_rack.hellfire;

import rbasamoyai.createbigcannons.munitions.config.components.BallisticPropertiesComponent;

public record HellFireProperty(BallisticPropertiesComponent ballistic, int thrustTime, float maxPivot, float steadyVel, int lifeTime, float explosion) {
}
