/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.content.kinetics.transmission.sequencer.SequencedGearshiftBlockEntity$SequenceContext
 *  com.simibubi.create.content.kinetics.transmission.sequencer.SequencerInstructions
 *  net.minecraft.nbt.CompoundTag
 */
package com.verr1.controlcraft.content.create;

import com.simibubi.create.content.kinetics.transmission.sequencer.SequencedGearshiftBlockEntity;
import com.simibubi.create.content.kinetics.transmission.sequencer.SequencerInstructions;
import com.verr1.controlcraft.content.blocks.slider.KinematicSliderBlockEntity;
import com.verr1.controlcraft.foundation.api.IKineticPeripheral;
import com.verr1.controlcraft.foundation.executor.Executor;
import com.verr1.controlcraft.foundation.executor.executables.IntervalExecutable;
import com.verr1.controlcraft.foundation.type.descriptive.TargetMode;
import com.verr1.controlcraft.utils.MathUtils;
import net.minecraft.nbt.CompoundTag;

public class KSliderKineticPeripheral
implements IKineticPeripheral {
    private final Executor executor = new Executor();
    private final KinematicSliderBlockEntity slider;
    private float current = 0.0f;
    private boolean enabled = true;

    public KSliderKineticPeripheral(KinematicSliderBlockEntity slider) {
        this.slider = slider;
    }

    private void updateVelocity() {
        this.slider.getController().setControlTarget(MathUtils.toControlCraftLinear(this.current));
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
                this.slider.getController().setControlTarget(targetDistance);
            } else if (this.slider.getTargetMode() == TargetMode.VELOCITY) {
                double targetDistance = MathUtils.clamp(this.slider.getSlideDistance() + (double)Math.signum(context.current()) * context.context().getEffectiveValue((double)context.current()), 0.0, 32.0);
                double speed = Math.abs(MathUtils.toControlCraftLinear(this.current));
                this.executor.execute((Object)"p_velocity", new IntervalExecutable(() -> {
                    double comp;
                    double err = targetDistance - this.slider.getController().getTarget();
                    double control = err > (comp = Math.pow(10.0, this.slider.getCompliance())) ? speed : (err < -comp ? -speed : 0.0);
                    this.slider.getController().setControlTarget(MathUtils.clamp(control, err * 20.0));
                }, () -> this.slider.getController().setControlTarget(0.0), 1, 40));
            }
        } else if (this.slider.getTargetMode() == TargetMode.VELOCITY) {
            this.updateVelocity();
        }
    }

    public void tick() {
        if (!this.enabled) {
            return;
        }
        this.executor.tick();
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

