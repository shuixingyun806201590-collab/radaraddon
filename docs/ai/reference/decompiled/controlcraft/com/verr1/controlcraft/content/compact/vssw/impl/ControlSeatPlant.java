/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.shao.valkyrien_space_war.block.seat.base.BaseShipControlSeatBE
 */
package com.verr1.controlcraft.content.compact.vssw.impl;

import com.verr1.controlcraft.foundation.cimulink.game.peripheral.Plant;
import net.shao.valkyrien_space_war.block.seat.base.BaseShipControlSeatBE;

public class ControlSeatPlant
extends Plant {
    public ControlSeatPlant(BaseShipControlSeatBE seat) {
        super(new Plant.builder().out("FrontBack", () -> ControlSeatPlant.safeGet(seat.input, 0) - ControlSeatPlant.safeGet(seat.input, 1)).out("LeftRight", () -> ControlSeatPlant.safeGet(seat.input, 3) - ControlSeatPlant.safeGet(seat.input, 2)).out("UpDown", () -> ControlSeatPlant.safeGet(seat.input, 4) - ControlSeatPlant.safeGet(seat.input, 5)).out("Roll", () -> ControlSeatPlant.safeGet(seat.input, 7) - ControlSeatPlant.safeGet(seat.input, 6)).out("Yaw", () -> ControlSeatPlant.safeGet(seat.input, 9) - ControlSeatPlant.safeGet(seat.input, 8)).out("Pitch", () -> ControlSeatPlant.safeGet(seat.input, 10) - ControlSeatPlant.safeGet(seat.input, 11)).out("Fire", () -> ControlSeatPlant.safeGet(seat.input, 12)));
    }

    public static double safeGet(float[] input, int index) {
        if (input == null) {
            return 0.0;
        }
        if (index < 0 || index >= input.length) {
            return 0.0;
        }
        return input[index];
    }
}

