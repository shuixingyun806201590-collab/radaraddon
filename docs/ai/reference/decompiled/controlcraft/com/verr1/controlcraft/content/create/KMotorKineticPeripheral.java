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
import com.verr1.controlcraft.content.blocks.motor.AbstractKinematicMotor;
import com.verr1.controlcraft.foundation.api.IKineticPeripheral;
import com.verr1.controlcraft.foundation.executor.Executor;
import com.verr1.controlcraft.foundation.executor.executables.IntervalExecutable;
import com.verr1.controlcraft.foundation.type.descriptive.TargetMode;
import com.verr1.controlcraft.utils.MathUtils;
import net.minecraft.nbt.CompoundTag;

public class KMotorKineticPeripheral
implements IKineticPeripheral {
    private final Executor executor = new Executor();
    private final AbstractKinematicMotor motor;
    private float current = 0.0f;
    private boolean enabled = true;

    public KMotorKineticPeripheral(AbstractKinematicMotor motor) {
        this.motor = motor;
    }

    private void updateVelocity() {
        this.motor.getController().setControlTarget(MathUtils.toControlCraftAngular(this.current));
    }

    @Override
    public void onSpeedChanged(IKineticPeripheral.KineticContext context) {
        if (!this.enabled) {
            return;
        }
        this.current = context.current();
        SequencedGearshiftBlockEntity.SequenceContext ctx = context.context();
        if (ctx != null && ctx.instruction() == SequencerInstructions.TURN_ANGLE) {
            if (this.motor.getTargetMode() == TargetMode.POSITION) {
                double targetAngle = MathUtils.radianReset(this.motor.getController().getTarget() + (double)Math.signum(context.current()) * Math.toRadians(context.context().getEffectiveValue((double)context.current())));
                this.motor.getController().setControlTarget(targetAngle);
            } else if (this.motor.getTargetMode() == TargetMode.VELOCITY) {
                double targetAngle = MathUtils.radianReset(this.motor.getServoAngle() + (double)Math.signum(context.current()) * Math.toRadians(context.context().getEffectiveValue((double)context.current())));
                double p = 4.0;
                double speed = Math.abs(MathUtils.toControlCraftAngular(this.current));
                this.executor.execute((Object)"p_velocity", new IntervalExecutable(() -> {
                    double comp;
                    double err = MathUtils.radianReset(targetAngle - this.motor.getController().getTarget());
                    double control = err > (comp = Math.pow(10.0, this.motor.getCompliance())) ? speed : (err < -comp ? -speed : 0.0);
                    this.motor.getController().setControlTarget(MathUtils.clamp(control, err * 20.0));
                }, () -> this.motor.getController().setControlTarget(0.0), 1, 40));
            }
        } else if (this.motor.getTargetMode() == TargetMode.VELOCITY) {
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

