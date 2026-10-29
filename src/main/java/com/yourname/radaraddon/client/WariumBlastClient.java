package com.yourname.radaraddon.client;

import com.yourname.radaraddon.init.ModParticles;
import com.yourname.radaraddon.init.ModSounds;
import com.yourname.radaraddon.munitions.WariumBlastTier;
import com.yourname.radaraddon.network.WariumBlastFxPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;

/**
 * Shock ring + chips + sooty streaks (particles only). No Warium fireballs or large smoke.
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

		double distSqr = mc.player == null ? 0.0 : mc.player.distanceToSqr(x, y, z);
		boolean seeRing = distSqr <= 220.0 * 220.0;
		boolean seeShards = distSqr <= 96.0 * 96.0;
		boolean seeSoot = distSqr <= 64.0 * 64.0;

		if (power > 7.0 && seeRing) {
			spawnAlways(level, ModParticles.WARIUM_SHOCK_RING.get(), x, y, z, 0.0, 0.0, 0.0);
		}

		int shards = seeShards ? (int) Math.min(24.0, 8.0 + 1.1 * power) : 0;
		if (!seeShards && distSqr <= 160.0 * 160.0) {
			shards = 6;
		}
		double speedLo = 3.2 + 0.05 * power;
		double speedHi = 6.4 + 0.12 * power;
		SimpleParticleType chip = ModParticles.WARIUM_FRAG.get();
		for (int i = 0; i < shards; i++) {
			double dx = Mth.nextDouble(rng, -1.0, 1.0);
			double dy = Mth.nextDouble(rng, -0.2, 1.0);
			double dz = Mth.nextDouble(rng, -1.0, 1.0);
			double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
			if (len < 1.0E-4) continue;
			dx /= len;
			dy /= len;
			dz /= len;
			double spd = Mth.nextDouble(rng, speedLo, speedHi);
			double ox = x + dx * 1.35;
			double oy = y + dy * 1.15 + 0.35;
			double oz = z + dz * 1.35;
			spawnAlways(level, chip, ox, oy, oz, dx * spd, dy * spd, dz * spd);
			if ((i % 6) == 0) {
				spawnAlways(level, ParticleTypes.CRIT, ox, oy, oz, dx * spd * 1.35, dy * spd * 1.35, dz * spd * 1.35);
			}
		}

		int sooty = seeSoot ? (int) Math.min(8.0, 3.0 + 0.18 * power) : 0;
		double sootLo = 1.6 + 0.04 * power;
		double sootHi = 3.4 + 0.08 * power;
		SimpleParticleType smokeFrag = ModParticles.WARIUM_SMOKE_SHRAPNEL.get();
		for (int i = 0; i < sooty; i++) {
			double dx = Mth.nextDouble(rng, -1.0, 1.0);
			double dy = Mth.nextDouble(rng, -0.15, 0.85);
			double dz = Mth.nextDouble(rng, -1.0, 1.0);
			double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
			if (len < 1.0E-4) continue;
			dx /= len;
			dy /= len;
			dz /= len;
			double spd = Mth.nextDouble(rng, sootLo, sootHi);
			spawnAlways(level, smokeFrag,
					x + dx * 0.8, y + 0.25 + dy * 0.6, z + dz * 0.8,
					dx * spd, dy * spd, dz * spd);
		}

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
