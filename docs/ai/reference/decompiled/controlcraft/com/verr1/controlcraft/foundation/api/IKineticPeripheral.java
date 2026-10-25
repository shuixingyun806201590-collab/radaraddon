/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.content.kinetics.transmission.sequencer.SequencedGearshiftBlockEntity$SequenceContext
 *  org.jetbrains.annotations.Nullable
 */
package com.verr1.controlcraft.foundation.api;

import com.simibubi.create.content.kinetics.transmission.sequencer.SequencedGearshiftBlockEntity;
import org.jetbrains.annotations.Nullable;

public interface IKineticPeripheral {
    public void onSpeedChanged(KineticContext var1);

    public record KineticContext(float current, float prev, @Nullable SequencedGearshiftBlockEntity.SequenceContext context) {
    }
}

