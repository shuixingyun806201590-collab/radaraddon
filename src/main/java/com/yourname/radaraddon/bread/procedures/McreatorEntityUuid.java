package com.yourname.radaraddon.bread.procedures;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * MCreator {@code entityFromStringUUID}。必须独立顶层类，禁止 Procedure 匿名 {@code $1}。
 */
public final class McreatorEntityUuid {
	private McreatorEntityUuid() {}

	@Nullable
	public static Entity fromString(String uuid, @Nullable Level world) {
		if (!(world instanceof ServerLevel server) || uuid == null || uuid.isEmpty()) return null;
		try {
			return server.getEntity(UUID.fromString(uuid));
		} catch (Exception ignored) {
			return null;
		}
	}
}
