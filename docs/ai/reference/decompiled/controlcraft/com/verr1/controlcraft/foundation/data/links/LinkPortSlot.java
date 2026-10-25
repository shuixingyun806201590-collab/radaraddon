/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.foundation.blockEntity.behaviour.ValueBoxTransform$Sided
 *  com.simibubi.create.foundation.utility.VecHelper
 *  net.minecraft.core.Direction
 *  net.minecraft.core.Direction$AxisDirection
 *  net.minecraft.world.phys.Vec3
 */
package com.verr1.controlcraft.foundation.data.links;

import com.simibubi.create.foundation.blockEntity.behaviour.ValueBoxTransform;
import com.simibubi.create.foundation.utility.VecHelper;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

public class LinkPortSlot
extends ValueBoxTransform.Sided {
    private float y = 8.0f;
    private float x = 3.0f;
    private float z = 0.0f;

    public LinkPortSlot(float x, float y, float z) {
        this.y = y;
        this.x = x;
        this.z = z;
    }

    protected Vec3 getSouthLocation() {
        int signY;
        int n = signY = this.direction == Direction.DOWN ? -1 : 1;
        int signX = this.direction == Direction.DOWN ? 1 : (this.direction.m_122421_() == Direction.AxisDirection.POSITIVE ? 1 : -1);
        return VecHelper.voxelSpace((double)(8.0f + (float)signX * this.x), (double)(8.0f + (float)signY * this.y), (double)(8.0f + this.z));
    }
}

