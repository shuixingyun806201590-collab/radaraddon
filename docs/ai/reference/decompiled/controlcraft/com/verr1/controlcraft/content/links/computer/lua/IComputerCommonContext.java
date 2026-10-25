/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.core.BlockPos
 *  org.joml.Vector3dc
 */
package com.verr1.controlcraft.content.links.computer.lua;

import com.verr1.controlcraft.foundation.cimulink.core.api.IPhysAccess;
import com.verr1.controlcraft.foundation.cimulink.core.api.IWorldAccess;
import net.minecraft.core.BlockPos;
import org.joml.Vector3dc;

public interface IComputerCommonContext {
    public IPhysAccess getPhysAccess();

    public IWorldAccess getWorldAccess();

    public BlockPos m_58899_();

    public Vector3dc frontLocal();

    public Vector3dc front();

    public Vector3dc leftLocal();

    public Vector3dc left();

    public Vector3dc upLocal();

    public Vector3dc up();

    public Vector3dc positionModel();
}

