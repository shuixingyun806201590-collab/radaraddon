package com.verr1.taov.foundation.client.api;

import org.joml.Vector3dc;

@FunctionalInterface
public interface IProjector {
   ProjectionResult project(Vector3dc var1, IProjectionConfig var2);
}
