/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.core.SectionPos
 *  net.minecraft.server.level.ServerPlayer
 *  org.spongepowered.asm.mixin.Mixin
 *  org.spongepowered.asm.mixin.Unique
 */
package com.verr1.controlcraft.mixin.camera;

import com.verr1.controlcraft.mixinducks.IServerPlayerDuck;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(value={ServerPlayer.class}, priority=1400)
public class MixinServerPlayer
implements IServerPlayerDuck {
    @Unique
    private SectionPos controlcraft$lastSectionPos = SectionPos.m_123173_((int)0, (int)0, (int)0);

    @Override
    public SectionPos controlcraft$lastSectionPos() {
        return this.controlcraft$lastSectionPos;
    }

    @Override
    public void controlcraft$setLastSectionPos(SectionPos pos) {
        this.controlcraft$lastSectionPos = pos;
    }

    @Override
    public SectionPos controlcraft$getAndSetLastSectionPos(SectionPos newPos) {
        SectionPos oldPos = this.controlcraft$lastSectionPos;
        this.controlcraft$lastSectionPos = newPos;
        return oldPos;
    }
}

