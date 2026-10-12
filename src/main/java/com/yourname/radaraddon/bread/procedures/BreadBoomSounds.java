package com.yourname.radaraddon.bread.procedures;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * beta 里炸弹/导弹在世界里播的近爆+远爆。只播声音，不发 /particle。
 */
public final class BreadBoomSounds {

	private BreadBoomSounds() {}

	public static void heavyBomb(LevelAccessor world, double x, double y, double z) {
		pair(world, x, y, z,
				"radaraddon:bomb_explode_3", "radaraddon:explode_far_sound4",
				16.0F, 32.0F, SoundSource.NEUTRAL,
				0.8, 1.0, 0.7, 1.0);
	}

	public static void mediumOrJdam(LevelAccessor world, double x, double y, double z, boolean jdam) {
		if (jdam) {
			pair(world, x, y, z,
					"radaraddon:jdam_explode_near", "radaraddon:jdam_explode_far",
					48.0F, 64.0F, SoundSource.WEATHER,
					0.85, 1.05, 0.7, 1.0);
		} else {
			pair(world, x, y, z,
					"radaraddon:bomb_explode_3", "radaraddon:explode_far_sound4",
					16.0F, 32.0F, SoundSource.NEUTRAL,
					0.85, 1.05, 0.7, 1.0);
		}
	}

	private static void pair(LevelAccessor world, double x, double y, double z,
			String nearId, String farId, float nearVol, float farVol, SoundSource source,
			double nearPitch0, double nearPitch1, double farPitch0, double farPitch1) {
		if (!(world instanceof Level level)) return;
		SoundEvent near = ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation(nearId));
		SoundEvent far = ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation(farId));
		RandomSource rng = RandomSource.create();
		float nearPitch = (float) Mth.nextDouble(rng, nearPitch0, nearPitch1);
		float farPitch = (float) Mth.nextDouble(rng, farPitch0, farPitch1);
		if (!level.isClientSide()) {
			BlockPos pos = BlockPos.containing(x, y, z);
			if (near != null) level.playSound(null, pos, near, source, nearVol, nearPitch);
			if (far != null) level.playSound(null, pos, far, source, farVol, farPitch);
		} else {
			if (near != null) level.playLocalSound(x, y, z, near, source, nearVol, nearPitch, false);
			if (far != null) level.playLocalSound(x, y, z, far, source, farVol, farPitch, false);
		}
	}
}
