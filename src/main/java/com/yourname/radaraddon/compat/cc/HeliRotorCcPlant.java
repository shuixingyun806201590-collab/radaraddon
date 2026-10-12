package com.yourname.radaraddon.compat.cc;

import com.yourname.radaraddon.rotor.HeliRotorBlockEntity;
import com.verr1.controlcraft.foundation.cimulink.game.peripheral.Plant;

/**
 * Cimulink 端口与控制学喷气一致：thrust / horizontal / vertical。
 * 仅在控制学存在时由 {@link HeliRotorCcBridge} 反射构造。
 */
public final class HeliRotorCcPlant extends Plant {

    public HeliRotorCcPlant(HeliRotorBlockEntity rotor) {
        super(new Plant.builder()
                .in("thrust", rotor::setCommandedThrust)
                .in("horizontal", rotor::setHorizontalTilt)
                .in("vertical", rotor::setVerticalTilt));
    }
}
