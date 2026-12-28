package com.yourname.radaraddon.farshell;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

@FunctionalInterface
public interface FarDamageSink {
    void hit(ServerLevel level, long id, Vec3 at, float power, int disabled);
}
