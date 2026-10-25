/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.joml.Vector3d
 *  org.joml.Vector3dc
 */
package com.verr1.controlcraft.foundation.data.control;

import org.joml.Vector3d;
import org.joml.Vector3dc;

public record ImmutableVel(Vector3dc velocity, Vector3dc angularVelocity) {
    public static final ImmutableVel ZERO = new ImmutableVel((Vector3dc)new Vector3d(), (Vector3dc)new Vector3d());
}

