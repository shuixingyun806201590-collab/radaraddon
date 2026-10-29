package com.yourname.radaraddon.vehicle.wheel;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModSounds;
import com.yourname.radaraddon.init.ModParticles;
import com.yourname.radaraddon.init.ModSounds;
import com.yourname.radaraddon.vs2.VsPhysics;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * TR-4 履带中弹 / 断带 / 甩带 / 修理的服务端特效：粒子全用面包素材（火花、碎片、烟），声音用面包 / 本模组的金属声，Create 扳手声。
 * 船坞坐标先换成世界坐标再发（{@link #world}）。顶层类。
 */
public final class TrackDamageFx {
	private TrackDamageFx() {}

	/** 船坞坐标 → 世界坐标（不在船上原样返回）。 */
	public static Vec3 world(Level level, BlockPos shipyardBlock, Vec3 shipyardPoint) {
		Object ship = VsPhysics.shipAt(level, shipyardBlock);
		if (ship == null) return shipyardPoint;
		Vec3 w = VsPhysics.pointToWorld(ship, shipyardPoint, false);
		return w == null ? shipyardPoint : w;
	}

	/** 中弹：火花 + 碎片 + 一小团烟 + 金属撞击声；打断 / 打坏时再加崩断声和飞出去的履带板碎块。 */
	public static void hit(ServerLevel level, Vec3 at, boolean broke, boolean heat) {
		send(level, MianbaosModernwarfareModParticleTypes.SPARK.get(), at, 10, 0.15, 0.6);
		send(level, MianbaosModernwarfareModParticleTypes.SPARK_2.get(), at, 5, 0.1, 0.4);
		send(level, ModParticles.BACKFACE_CHIP.get(), at, broke ? 14 : 6, 0.1, 0.35);
		send(level, MianbaosModernwarfareModParticleTypes.SSMOKE_6SMALL.get(), at, heat ? 4 : 2, 0.15, 0.02);
		play(level, at, MianbaosModernwarfareModSounds.TURRET_HURT.get(), 2.0f, 0.85f + level.random.nextFloat() * 0.25f);
		if (broke) {
			send(level, ModParticles.WARIUM_FRAG.get(), at, 6, 0.2, 0.5);
			send(level, MianbaosModernwarfareModParticleTypes.SHRAPNELTRAILPARTICLE_2.get(), at, 4, 0.2, 0.3);
			play(level, at, crack(level), 2.5f, 0.8f);
		}
	}

	/** 履带从车上甩下来：沿着落地那条链冒尘、一串哗啦声。 */
	public static void thrown(ServerLevel level, Vec3 from, Vec3 to) {
		for (int k = 0; k <= 6; k++) {
			Vec3 p = from.lerp(to, k / 6.0);
			send(level, ModParticles.ROTOR_DUST.get(), p.add(0, 0.2, 0), 2, 0.3, 0.02);
		}
		play(level, from, ModSounds.WARIUM_BOUNCE.get(), 2.0f, 0.7f);
		play(level, to, crack(level), 1.6f, 0.6f);
	}

	/** TR-5 R1 拿起扳手开修（用户 10-29 给的录音）。 */
	public static void repairStart(ServerLevel level, Vec3 at) {
		play(level, at, ModSounds.TRACK_REPAIR_START.get(), 1.0f, 1.0f);
	}

	/** 修理中（每 0.4 s 一下火花）：TR-5 R1 每 0.8 s 一声用户录音的扳手拧动（录音 0.87 s，首尾接上近似连续）。 */
	public static void repairTick(ServerLevel level, BlockPos pos, Vec3 at, int step) {
		send(level, MianbaosModernwarfareModParticleTypes.SPARK.get(), at, 3, 0.08, 0.25);
		if (step % 2 == 0) play(level, at, ModSounds.TRACK_REPAIR_USE.get(), 1.0f, 0.95f + level.random.nextFloat() * 0.1f);
	}

	/** 修好了：TR-5 R1 收扳手那一声（用户录音）。 */
	public static void repaired(ServerLevel level, BlockPos pos, Vec3 at) {
		send(level, MianbaosModernwarfareModParticleTypes.SPARKWHITE.get(), at, 6, 0.2, 0.2);
		play(level, at, ModSounds.TRACK_REPAIR_END.get(), 1.0f, 1.0f);
	}

	private static SoundEvent crack(ServerLevel level) {
		int i = level.random.nextInt(3);
		return (i == 0 ? ModSounds.WARIUM_CRACK1 : i == 1 ? ModSounds.WARIUM_CRACK2 : ModSounds.WARIUM_CRACK3).get();
	}

	private static void send(ServerLevel level, @Nullable SimpleParticleType type, Vec3 at, int count, double spread, double speed) {
		if (type == null) return;
		level.sendParticles(type, at.x, at.y, at.z, count, spread, spread, spread, speed);
	}

	private static void play(ServerLevel level, Vec3 at, @Nullable SoundEvent sound, float volume, float pitch) {
		if (sound == null) return;
		level.playSound(null, at.x, at.y, at.z, sound, SoundSource.BLOCKS, volume, pitch);
	}
}
