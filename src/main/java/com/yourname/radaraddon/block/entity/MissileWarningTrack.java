package com.yourname.radaraddon.block.entity;

import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/**
 * 导弹告警航迹。必须独立顶层类：同步包解码会加载它，禁止 {@code MissileWarningBlockEntity$MissileTrack}。
 */
public record MissileWarningTrack(UUID id, Vec3 pos, Vec3 vel, double distance, String type,
		double ttiSec, boolean closing, float cpaM, byte engStatus, int ageTicks) {
    public MissileWarningTrack(UUID id, Vec3 pos, Vec3 vel, double distance, String type,
                               double ttiSec, boolean closing, float cpaM, byte engStatus) {
        this(id, pos, vel, distance, type, ttiSec, closing, cpaM, engStatus, 0);
    }
	public MissileWarningTrack(UUID id, Vec3 pos, Vec3 vel, double distance, String type) {
		this(id, pos, vel, distance, type, -1, false, 0f, (byte) 0);
	}
}
