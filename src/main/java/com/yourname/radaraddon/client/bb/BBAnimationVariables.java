package com.yourname.radaraddon.client.bb;

import java.util.HashMap;
import java.util.Map;

public final class BBAnimationVariables {
    public static final Map<String, Float> REGISTRY = new HashMap<>();

    private BBAnimationVariables() {}

    public static void register(String name) {
        REGISTRY.put(name, 0.0F);
    }

    public static void set(String name, float value) {
        REGISTRY.put(name, value);
    }

    public static float get(String name) {
        return REGISTRY.getOrDefault(name, 0.0F);
    }

    static {
        register("time");
        register("engine_rotation");
        register("pressing_interpolated_x");
        register("pressing_interpolated_y");
        register("pressing_interpolated_z");
        register("yaw");
        register("pitch");
        register("roll");
        register("velocity_x");
        register("velocity_y");
        register("velocity_z");
        register("turret_yaw");
        register("turret_pitch");
        register("turret_cooldown");
        register("balloon_pitch");
        register("balloon_roll");
        register("chest");
        register("gear_state");
        register("stick_animation");
    }
}
