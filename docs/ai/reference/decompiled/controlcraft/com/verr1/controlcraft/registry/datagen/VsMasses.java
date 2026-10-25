/*
 * Decompiled with CFR 0.152.
 */
package com.verr1.controlcraft.registry.datagen;

import com.verr1.controlcraft.content.blocks.motor.DynamicRevoluteMotorBlock;
import com.verr1.controlcraft.content.blocks.slider.DynamicSliderBlock;
import com.verr1.controlcraft.content.blocks.slider.KinematicSliderBlock;

public enum VsMasses {
    ANCHOR("anchor"),
    CAMERA("camera", 5.0),
    FLAP_BEARING("wing_controller"),
    JET_ENGINE("jet", 500.0),
    JET_RUDDER("jet_rudder", 5.0),
    REVOLUTE_JOINT("revolute_joint", 5.0),
    FREE_JOINT("sphere_hinge", 5.0),
    PIVOT_JOINT("pivot", 5.0),
    KINETIC_PROXY("kinetic_proxy"),
    CHUNK_LOADER("chunk_loader"),
    D_R_MOTOR(DynamicRevoluteMotorBlock.ID),
    D_J_MOTOR("joint"),
    K_R_MOTOR("constraint_revolute"),
    K_J_MOTOR("constraint_joint"),
    D_SLIDER(DynamicSliderBlock.ID),
    K_SLIDER(KinematicSliderBlock.ID),
    PROPELLER_CONTROLLER("propeller_controller", 50.0),
    PROPELLER("propeller", 5.0),
    RECEIVER("receiver", 5.0),
    TRANSMITTER("transmitter", 5.0),
    SPATIAL_ANCHOR("spatial_anchor", 500.0),
    REDSTONE_TERMINAL("terminal", 5.0),
    SPINAL("spinalyzer", 5.0),
    KINETIC_RESISTOR("kinetic_resistor", 100.0),
    COMPACT_FLAP("compact_flap", 5.0),
    LOGIC_GATES("logic_gates", 1.0),
    FLEXIBLE_LOGIC_GATE("flexible_gate", 1.0),
    FF("ff", 1.0),
    INPUT("input_link", 1.0),
    OUTPUT("output_link", 1.0),
    SHIFTER("shifter", 1.0),
    FMA("fma", 1.0),
    MUX("mux", 1.0),
    COMPARATOR("comparator", 1.0),
    PROXY("link_proxy", 1.0),
    CIRCUIT("circuit", 1.0),
    DC("dc", 1.0),
    FUNC("functions", 1.0),
    IMU("link_sensor", 1.0),
    SCOPE("scope", 10.0),
    CC_BRIDGE("cc_bridge", 1.0),
    BUS("link_bus", 1.0),
    TWEAKERMINAL("tweakerminal", 5.0);

    public final String ID;
    public final double mass;

    private VsMasses(String ID, double mass) {
        this.ID = ID;
        this.mass = mass;
    }

    private VsMasses(String ID) {
        this.ID = ID;
        this.mass = 100.0;
    }
}

