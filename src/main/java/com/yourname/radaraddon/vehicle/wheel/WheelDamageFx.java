package com.yourname.radaraddon.vehicle.wheel;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import com.yourname.radaraddon.init.ModParticles;
import com.yourname.radaraddon.init.ModSounds;
import javax.annotation.Nullable;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

/**
 * WD-1 车轮 / 汽车轮胎 / 起落架机轮中弹 / 爆胎 / 打飞 / 修理的服务端特效（照 {@link TrackDamageFx}）：粒子全用面包 / 本模组素材（火花、碎屑、烟），
 * 声音复用履带那几组用户录音（不新增声音事件）。调用方先把船坞坐标换成世界坐标（{@link TrackDamageFx#world}）。顶层类。
 */
public final class WheelDamageFx {
	private WheelDamageFx() {}

	/**
	 * 中弹（{@code before} / {@code after} = {@link WheelDamage} 状态）：火花 + 碎屑；这一发打飞 = 碎块 + 打烂那一声；这一发爆胎 = 崩断那一声 + 一团烟；
	 * 其余 = 机炮小口径命中（35% 叠一声跳弹）/ 大口径与破甲命中。
	 */
	public static void hit(ServerLevel level, Vec3 at, int before, int after, boolean heat, boolean small) {
		send(level, MianbaosModernwarfareModParticleTypes.SPARK.get(), at, 10, 0.15, 0.6);
		send(level, MianbaosModernwarfareModParticleTypes.SPARK_2.get(), at, 5, 0.1, 0.4);
		send(level, ModParticles.BACKFACE_CHIP.get(), at, after != before ? 12 : 6, 0.1, 0.35);
		if (after == WheelDamage.GONE && before != WheelDamage.GONE) {
			send(level, ModParticles.WARIUM_FRAG.get(), at, 6, 0.2, 0.5);
			send(level, MianbaosModernwarfareModParticleTypes.SHRAPNELTRAILPARTICLE_2.get(), at, 4, 0.2, 0.3);
			play(level, at, ModSounds.TRACK_DESTROYED.get(), 1.0f, 0.95f + level.random.nextFloat() * 0.1f);
		} else if (after == WheelDamage.FLAT && before == WheelDamage.OK) {
			send(level, MianbaosModernwarfareModParticleTypes.SSMOKE_6SMALL.get(), at, 8, 0.25, 0.03);
			play(level, at, ModSounds.TRACK_SNAP.get(), 1.0f, 0.95f + level.random.nextFloat() * 0.1f);
		} else if (small && !heat) {
			send(level, MianbaosModernwarfareModParticleTypes.SSMOKE_6SMALL.get(), at, 2, 0.15, 0.02);
			play(level, at, ModSounds.TRACK_HIT_SMALL.get(), 1.0f, 0.95f + level.random.nextFloat() * 0.1f);
			if (level.random.nextFloat() < 0.35f) play(level, at, ModSounds.TRACK_RICOCHET.get(), 1.0f, 0.9f + level.random.nextFloat() * 0.2f);
		} else {
			send(level, MianbaosModernwarfareModParticleTypes.SSMOKE_6SMALL.get(), at, heat ? 4 : 2, 0.15, 0.02);
			play(level, at, ModSounds.TRACK_HIT_BIG.get(), 1.0f, 0.95f + level.random.nextFloat() * 0.1f);
		}
	}

	/** 轮子被打飞那一下在轮子那里再崩一团碎块（声音已在 {@link #hit} 里）。 */
	public static void knockedOff(ServerLevel level, Vec3 at) {
		send(level, ModParticles.WARIUM_FRAG.get(), at, 8, 0.25, 0.5);
		send(level, ModParticles.BACKFACE_CHIP.get(), at, 10, 0.2, 0.4);
	}

	/** 拿起扳手开修（履带同一段用户录音）。 */
	public static void repairStart(ServerLevel level, Vec3 at) {
		play(level, at, ModSounds.TRACK_REPAIR_START.get(), 1.0f, 1.0f);
	}

	/** 修理中（每 0.4 s 一下火花，每 0.8 s 一声扳手拧动）。 */
	public static void repairTick(ServerLevel level, Vec3 at, int step) {
		send(level, MianbaosModernwarfareModParticleTypes.SPARK.get(), at, 3, 0.08, 0.25);
		if (step % 2 == 0) play(level, at, ModSounds.TRACK_REPAIR_USE.get(), 1.0f, 0.95f + level.random.nextFloat() * 0.1f);
	}

	/** 修好了：收扳手那一声。 */
	public static void repaired(ServerLevel level, Vec3 at) {
		send(level, MianbaosModernwarfareModParticleTypes.SPARKWHITE.get(), at, 6, 0.2, 0.2);
		play(level, at, ModSounds.TRACK_REPAIR_END.get(), 1.0f, 1.0f);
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
