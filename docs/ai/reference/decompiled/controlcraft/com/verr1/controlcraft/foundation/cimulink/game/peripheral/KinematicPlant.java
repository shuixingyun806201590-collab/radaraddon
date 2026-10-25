/*
 * Decompiled with CFR 0.152.
 */
package com.verr1.controlcraft.foundation.cimulink.game.peripheral;

import com.verr1.controlcraft.content.blocks.motor.AbstractKinematicMotor;
import com.verr1.controlcraft.content.blocks.slider.KinematicSliderBlockEntity;
import com.verr1.controlcraft.foundation.cimulink.game.peripheral.Plant;

public class KinematicPlant
extends Plant {
    public KinematicPlant(KinematicDevice device) {
        super(new Plant.builder().in("target", device::setControlTarget).out("current", device::currentValue).out("control", device::currentControlValue));
    }

    public static interface KinematicDevice {
        public void setControlTarget(double var1);

        public double currentValue();

        public double currentControlValue();

        public static KinematicDevice of(final AbstractKinematicMotor motor) {
            return new KinematicDevice(){

                @Override
                public void setControlTarget(double target) {
                    motor.getController().setControlTarget(target);
                }

                @Override
                public double currentValue() {
                    return motor.getServoAngle();
                }

                @Override
                public double currentControlValue() {
                    return motor.getController().getTarget();
                }
            };
        }

        public static KinematicDevice of(final KinematicSliderBlockEntity slider) {
            return new KinematicDevice(){

                @Override
                public void setControlTarget(double target) {
                    slider.getController().setControlTarget(target);
                }

                @Override
                public double currentValue() {
                    return slider.getSlideDistance();
                }

                @Override
                public double currentControlValue() {
                    return slider.getController().getControlTarget();
                }
            };
        }
    }
}

