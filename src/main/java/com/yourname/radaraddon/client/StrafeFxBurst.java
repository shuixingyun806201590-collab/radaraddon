package com.yourname.radaraddon.client;

import net.minecraft.world.phys.Vec3;

/** 一个真实命中产生的一组短时网格；不是 ParticleEngine 粒子。 */
public record StrafeFxBurst(Vec3 at, Vec3 back, long born, int color, boolean metal, boolean air, long seed) {}
