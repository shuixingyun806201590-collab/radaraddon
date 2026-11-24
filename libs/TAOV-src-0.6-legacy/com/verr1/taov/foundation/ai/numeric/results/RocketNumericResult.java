package com.verr1.taov.foundation.ai.numeric.results;

import org.joml.Vector3dc;

public record RocketNumericResult(Vector3dc endPosition, Vector3dc endVelocity, double t, boolean arrive) {
}
