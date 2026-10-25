/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.joml.Vector3d
 */
package com.verr1.controlcraft.foundation.data.logical;

import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import org.joml.Vector3d;

public record LogicalPropeller(boolean canDrive, Vector3d direction, double speed, double THRUST_RATIO, double TORQUE_RATIO, WorldBlockPos pos) {
}
