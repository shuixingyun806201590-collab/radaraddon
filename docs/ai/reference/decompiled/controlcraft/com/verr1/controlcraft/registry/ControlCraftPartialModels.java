/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.jozufozu.flywheel.core.PartialModel
 */
package com.verr1.controlcraft.registry;

import com.jozufozu.flywheel.core.PartialModel;
import com.verr1.controlcraft.ControlCraft;

public class ControlCraftPartialModels {
    public static final PartialModel NORMAL_PROPELLER = ControlCraftPartialModels.block("simple_propeller");
    public static final PartialModel NORMAL_PROPELLER_CENTER = ControlCraftPartialModels.block("simple_propeller_center");
    public static final PartialModel SPINALYZR_AXES = ControlCraftPartialModels.block("spinalyzer_axes");
    public static final PartialModel SERVO_TOP = ControlCraftPartialModels.block("servo_top");
    public static final PartialModel CONSTRAINT_SERVO_TOP = ControlCraftPartialModels.block("constraint_revolute_top");
    public static final PartialModel WING_CONTROLLER_TOP = ControlCraftPartialModels.block("wing_controller_top");
    public static final PartialModel WING_CONTROLLER_TOP_WIDER = ControlCraftPartialModels.block("wing_controller_top_wider");
    public static final PartialModel WING_CONTROLLER_TOP_O = ControlCraftPartialModels.block("wing_controller_top_o");
    public static final PartialModel CAMERA_LENS = ControlCraftPartialModels.block("camera_lens");
    public static final PartialModel CAMERA_YAW = ControlCraftPartialModels.block("camera_yaw");
    public static final PartialModel RUDDER_PART = ControlCraftPartialModels.block("rudder");
    public static final PartialModel JET_RUDDER_FLAME = ControlCraftPartialModels.block("jet_rudder_flame");
    public static final PartialModel SOCKET = ControlCraftPartialModels.block("socket");
    public static final PartialModel SPATIAL_CORE = ControlCraftPartialModels.block("spatial_core");
    public static final PartialModel SLIDER_TOP = ControlCraftPartialModels.block("slider_top");
    public static final PartialModel CONSTRAINT_SLIDER_TOP = ControlCraftPartialModels.block("constraint_slider_top");
    public static final PartialModel SLIDER_PILLAR = ControlCraftPartialModels.block("slider_pillar");

    private static PartialModel block(String path) {
        return new PartialModel(ControlCraft.asResource("block/" + path));
    }

    public static void init() {
    }
}

