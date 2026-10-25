/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.core.BlockPos
 *  net.minecraft.core.Direction
 *  net.minecraft.server.level.ServerLevel
 *  net.minecraft.world.level.Level
 *  org.joml.Quaterniondc
 *  org.joml.Vector3dc
 */
package com.verr1.controlcraft.foundation.api;

import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import org.joml.Quaterniondc;
import org.joml.Vector3dc;

public interface ISpatialTarget {
    public ServerLevel level();

    public BlockPos pos();

    default public WorldBlockPos levelPos() {
        return WorldBlockPos.of((Level)this.level(), this.pos());
    }

    public Direction align();

    public Direction forward();

    public long shipID();

    public String dimensionID();

    public boolean isStatic();

    public long protocol();

    public Quaterniondc qBase();

    public Vector3dc vPos();
}

