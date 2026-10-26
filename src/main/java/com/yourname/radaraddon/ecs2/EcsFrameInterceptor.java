package com.yourname.radaraddon.ecs2;

import java.util.UUID;

/**
 * One own interceptor in flight, relative to the console (blocks), with the predicted intercept point.
 * {@code pip} false when no intercept solution exists.
 */
public record EcsFrameInterceptor(UUID threat, int kind, float x, float y, float z, float vx, float vz,
                                  boolean pip, float px, float pz) {}
