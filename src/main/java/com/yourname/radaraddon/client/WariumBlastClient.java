package com.yourname.radaraddon.client;

import com.yourname.radaraddon.init.ModParticles;
import com.yourname.radaraddon.init.ModSounds;
import com.yourname.radaraddon.munitions.WariumBlastTier;
import com.yourname.radaraddon.network.WariumBlastFxPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;

/**
 * Conventional pressure/debris presentation and existing sounds. No gameplay explosion or damage.
 */
public final class WariumBlastClient {

	private WariumBlastClient() {}

	public static void play(WariumBlastFxPacket msg) {
		Minecraft mc = Minecraft.getInstance();
		ClientLevel level = mc.level;
		if (level == null) return;
		double x = msg.x;
		double y = msg.y;
		double z = msg.z;
		double power = msg.power;
		if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z) || !Double.isFinite(power)) return;

		RandomSource rng = RandomSource.create();
		WariumBlastTier tier = WariumBlastTier.of(power);
		double pitchShift = power / 10.0;
		float rumblePitch = (float) Mth.nextDouble(rng, tier.rumbleMin, tier.rumbleMax)
				- (tier == WariumBlastTier.COLOSSAL ? 0.0F : (float) pitchShift);
		float farPitch = (float) Mth.nextDouble(rng, tier.farMinP, tier.farMaxP)
				- (tier == WariumBlastTier.COLOSSAL ? 0.0F : (float) (pitchShift / 2.0));
		float nearPitch = (float) Mth.nextDouble(rng, tier.nearMinP, tier.nearMaxP)
				- (tier == WariumBlastTier.COLOSSAL ? 0.0F : (float) (pitchShift / 3.0));

		float rumbleVol = power >= 30.0 ? 800.0F : 200.0F;
		if (msg.playAudio) {
			playAt(level, x, y, z, ModSounds.WARIUM_FARBLAST.get(), rumbleVol, rumblePitch);
			playAt(level, x, y, z, tier.farSound(), tier.farVol, farPitch);
			playAt(level, x, y, z, tier.nearSound(), tier.nearVol, nearPitch);
		}

		ConventionalShockwave.spawn(x, y, z, power);
        // The new independent debris lifecycle replaces the old short-lived chip/soot burst.
        // Leave Bread's own particles and the shared sonic-boom particle registry untouched.
        var at = net.minecraft.core.BlockPos.containing(x, y, z);
        boolean submerged = level.hasChunkAt(at) && level.getFluidState(at).is(net.minecraft.tags.FluidTags.WATER);
        if (submerged) return;

		if (Math.abs(power - 10.0F) < 0.51F) {
			SimpleParticleType burst = ModParticles.CLUSTER_BURST.get();
			for (int i = 0; i < 6; i++) {
				double dx = Mth.nextDouble(rng, -1.0, 1.0);
				double dz = Mth.nextDouble(rng, -1.0, 1.0);
				double len = Math.sqrt(dx * dx + dz * dz);
				if (len < 1.0E-4) continue;
				dx /= len;
				dz /= len;
				spawnAlways(level, burst, x, y + 0.4, z, dx * 0.55, 0.22, dz * 0.55);
			}
		}

		if (msg.playAudio && mc.player != null && mc.player.distanceToSqr(x, y, z) < 56.0 * 56.0) {
			int n = 2 + rng.nextInt(3);
			for (int i = 0; i < n; i++) {
				SoundEvent wizz = switch (rng.nextInt(3)) {
					case 0 -> ModSounds.WARIUM_WIZZ1.get();
					case 1 -> ModSounds.WARIUM_WIZZ2.get();
					default -> ModSounds.WARIUM_WIZZ3.get();
				};
				playAt(level,
						x + Mth.nextDouble(rng, -10.0, 10.0),
						y + Mth.nextDouble(rng, -2.0, 7.0),
						z + Mth.nextDouble(rng, -10.0, 10.0),
						wizz, 1.4F, 0.9F + rng.nextFloat() * 0.25F);
			}
		}
	}

	private static void spawnAlways(ClientLevel level, ParticleOptions type,
									double x, double y, double z, double vx, double vy, double vz) {
		level.addAlwaysVisibleParticle(type, true, x, y, z, vx, vy, vz);
	}

	private static void playAt(ClientLevel level, double x, double y, double z, SoundEvent snd, float vol, float pitch) {
		if (snd == null) return;
		level.playLocalSound(x, y, z, snd, SoundSource.WEATHER, vol, pitch, false);
	}
}
