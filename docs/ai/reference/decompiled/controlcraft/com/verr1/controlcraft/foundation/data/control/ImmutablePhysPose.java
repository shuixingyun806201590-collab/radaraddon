/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.jetbrains.annotations.NotNull
 *  org.joml.Quaterniond
 *  org.joml.Quaterniondc
 *  org.joml.Vector3d
 *  org.joml.Vector3dc
 */
package com.verr1.controlcraft.foundation.data.control;

import com.verr1.controlcraft.foundation.vsapi.PhysPose;
import org.jetbrains.annotations.NotNull;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public record ImmutablePhysPose(Vector3dc pos, Quaterniondc rot) implements PhysPose
{
    public static ImmutablePhysPose EMPTY = new ImmutablePhysPose((Vector3dc)new Vector3d(), (Quaterniondc)new Quaterniond());

    public static ImmutablePhysPose of(Vector3dc pos, Quaterniondc rot) {
        return new ImmutablePhysPose((Vector3dc)new Vector3d(pos), (Quaterniondc)new Quaterniond(rot));
    }

    @Override
    @NotNull
    public Vector3dc getPos() {
        return this.pos;
    }

    @Override
    @NotNull
    public Quaterniondc getRot() {
        return this.rot;
    }
}

