package com.verr1.taov.foundation.ai.numeric.results;

import org.joml.Vector3dc;

public record Vector3dResult(Vector3dc value, String status) implements Result<Vector3dc> {
}
