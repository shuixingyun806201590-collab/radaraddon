package com.yourname.radaraddon.ordnance;

import com.yourname.radaraddon.init.ModSounds;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

/**
 * 弹道导弹近/远发射与爆炸；巡航循环。高空突防不再播下落尖啸。
 * 独立顶层类，禁止内部类型走 tick。
 */
public final class OrdinanceFlightAudio {

	/** 发射一拍约 14s，这段内不叠巡航循环。 */
	private static final int LAUNCH_CLIP_TICKS = 280;

	private OrdinanceFlightAudio() {}

	public static void playLaunch(ServerLevel level, Vec3 at) {
		if (level == null || at == null) {
			return;
		}
		level.playSound(null, at.x, at.y, at.z, ModSounds.ORDINANCE_LAUNCH.get(),
				SoundSource.WEATHER, 28.0F, 1.0F);
		level.playSound(null, at.x, at.y, at.z, ModSounds.ORDINANCE_LAUNCH_FAR.get(),
				SoundSource.WEATHER, 40.0F, 1.0F);
	}

	public static void playDetonate(ServerLevel level, double x, double y, double z) {
		if (level == null) {
			return;
		}
		level.playSound(null, x, y, z, ModSounds.ORDINANCE_EXPLODE_NEAR.get(),
				SoundSource.WEATHER, 48.0F, 1.0F);
		level.playSound(null, x, y, z, ModSounds.ORDINANCE_EXPLODE_FAR.get(),
				SoundSource.WEATHER, 64.0F, 1.0F);
	}

	public static void tick(OrdinanceMissileEntity missile) {
		if (missile == null || !missile.isAlive() || missile.level().isClientSide()) {
			return;
		}
		if (!(missile.level() instanceof ServerLevel sl)) {
			return;
		}
		if (!missile.engineLit()) {
			return;
		}
		CompoundTag nbt = missile.getPersistentData();
		int age = nbt.getInt(OrdinanceBallisticFlight.NBT_AGE);
		if (age < LAUNCH_CLIP_TICKS) {
			return;
		}
		if (age % 16 == 0) {
			sl.playSound(null, missile.getX(), missile.getY(), missile.getZ(),
					ModSounds.ORDINANCE_CRUISE.get(), SoundSource.WEATHER, 12.0F, 0.70F);
		}
	}
}
