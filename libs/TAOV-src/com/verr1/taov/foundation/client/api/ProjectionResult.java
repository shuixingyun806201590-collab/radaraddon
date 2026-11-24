package com.verr1.taov.foundation.client.api;

import org.joml.Vector2d;
import org.joml.Vector2dc;

public record ProjectionResult(Vector2dc value, boolean invalid) {
   public static final ProjectionResult NEGLECTED = new ProjectionResult(new Vector2d(), true);
}
