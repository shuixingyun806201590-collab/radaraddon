/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.core.BlockPos
 *  net.minecraft.core.Position
 *  net.minecraft.core.SectionPos
 *  net.minecraft.world.phys.Vec3
 */
package com.verr1.controlcraft.foundation.camera;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Position;
import net.minecraft.core.SectionPos;
import net.minecraft.world.phys.Vec3;

public class CameraMovementTracker {
    private final BlockPos cameraPos;
    private SectionPos lastSectionPos;

    public CameraMovementTracker(BlockPos cameraPos) {
        this.cameraPos = cameraPos;
        this.lastSectionPos = SectionPos.m_235863_((Position)Vec3.f_82478_);
    }

    public BlockPos cameraPos() {
        return this.cameraPos;
    }

    public SectionPos lastSectionPos() {
        return this.lastSectionPos;
    }

    public void setLastSectionPos(SectionPos lastSectionPos) {
        this.lastSectionPos = lastSectionPos;
    }
}

