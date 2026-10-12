package com.yourname.radaraddon.client.worldmap;

import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;

/** GPS 世界图弹药轨迹。必须独立顶层类，禁止 {@code WorldMapSaClient$Track}。 */
public final class WorldMapSaTrack {
    public final ArrayDeque<Vec3> pts = new ArrayDeque<>();
    public float vx, vz;
    public byte type;
    public long lastTick;
}
