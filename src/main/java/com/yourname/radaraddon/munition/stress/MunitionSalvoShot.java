package com.yourname.radaraddon.munition.stress;

/** One planned round. Velocity is metres per second. */
public record MunitionSalvoShot(int kind, double x, double y, double z, double vx, double vy, double vz) {}
