/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.content.kinetics.transmission.sequencer.SequencedGearshiftBlockEntity$SequenceContext
 *  com.simibubi.create.content.kinetics.transmission.sequencer.SequencerInstructions
 *  net.minecraft.nbt.CompoundTag
 *  org.jetbrains.annotations.NotNull
 */
package com.verr1.controlcraft.content.create;

import com.simibubi.create.content.kinetics.transmission.sequencer.SequencedGearshiftBlockEntity;
import com.simibubi.create.content.kinetics.transmission.sequencer.SequencerInstructions;
import com.verr1.controlcraft.content.blocks.slider.DynamicSliderBlockEntity;
import com.verr1.controlcraft.content.valkyrienskies.attachments.Observer;
import com.verr1.controlcraft.foundation.api.IKineticPeripheral;
import com.verr1.controlcraft.foundation.data.ExpirableListener;
import com.verr1.controlcraft.foundation.data.ShipPhysics;
import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import com.verr1.controlcraft.foundation.executor.Executor;
import com.verr1.controlcraft.foundation.executor.executables.IntervalExecutable;
import com.verr1.controlcraft.foundation.type.descriptive.TargetMode;
import com.verr1.controlcraft.utils.MathUtils;
import java.util.Optional;
import net.minecraft.nbt.CompoundTag;
import org.jetbrains.annotations.NotNull;

public class DSliderKineticPeripheral
implements IKineticPeripheral {
    private final Executor executor = new Executor();
    private final DynamicSliderBlockEntity slider;
    private float current = 0.0f;
    private boolean enabled = true;
    private int lazyTick = 0;
    private final int lazyTickRate = 20;

    public DSliderKineticPeripheral(@NotNull DynamicSliderBlockEntity motor) {
        this.slider = motor;
    }

    private void updateVelocity() {
        this.slider.setTarget(MathUtils.toControlCraftLinear(this.current));
    }

    @Override
    public void onSpeedChanged(IKineticPeripheral.KineticContext context) {
        if (!this.enabled) {
            return;
        }
        this.current = context.current();
        SequencedGearshiftBlockEntity.SequenceContext ctx = context.context();
        if (ctx != null && ctx.instruction() == SequencerInstructions.TURN_DISTANCE) {
            if (this.slider.getTargetMode() == TargetMode.POSITION) {
                double targetDistance = MathUtils.clamp(this.slider.getController().getTarget() + (double)Math.signum(context.current()) * context.context().getEffectiveValue((double)context.current()), 0.0, 32.0);
                this.slider.setTarget(targetDistance);
            } else if (this.slider.getTargetMode() == TargetMode.VELOCITY) {
                double targetDistance = MathUtils.clamp(this.slider.getSlideDistance() + (double)Math.signum(context.current()) * context.context().getEffectiveValue((double)context.current()), 0.0, 32.0);
                double p = 4.0;
                double speed = MathUtils.toControlCraftLinear(context.current());
                this.executor.execute((Object)"p_velocity", new IntervalExecutable(() -> this.slider.setTarget(MathUtils.clamp(p * (targetDistance - this.slider.getSlideDistance()), speed)), () -> this.slider.setTarget(0.0), 1, 120));
            }
        } else if (this.slider.getTargetMode() == TargetMode.VELOCITY) {
            this.updateVelocity();
        }
    }

    public void syncInducer() {
        Optional.ofNullable(this.slider.getCompanionServerShip()).map(Observer::getOrCreate).ifPresent(inducer -> inducer.replace(WorldBlockPos.of(this.slider.m_58904_(), this.slider.m_58899_()), new ExpirableListener<ShipPhysics>($ -> this.executor.tick(), 80)));
    }

    public void lazyTick() {
        if (--this.lazyTick > 0) {
            return;
        }
        this.lazyTick = 20;
        this.syncInducer();
    }

    public void tick() {
        if (!this.enabled) {
            return;
        }
        this.lazyTick();
    }

    public CompoundTag serialize() {
        CompoundTag tag = new CompoundTag();
        tag.m_128350_("speed", this.current);
        tag.m_128379_("enabled", this.enabled);
        return tag;
    }

    public void deserialize(CompoundTag tag) {
        this.current = tag.m_128457_("speed");
        this.enabled = tag.m_128471_("enabled");
    }
}

