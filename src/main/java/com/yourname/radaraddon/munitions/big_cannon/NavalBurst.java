package com.yourname.radaraddon.munitions.big_cannon;

import com.yourname.radaraddon.bread.procedures.AgmVsBlastHelper;
import com.yourname.radaraddon.munitions.AiCombatMass;
import com.yourname.radaraddon.munitions.TaovHeBlast;
import com.yourname.radaraddon.munitions.WeaponSpectacle;
import com.yourname.radaraddon.init.ModSounds;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.Position;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * 舰炮弹命中：远距演出 + 巨炮专用近远爆音 + TAOV HE。顶层类。
 */
public final class NavalBurst {

	public static final float AP_BURST_POWER = 10.0F;

	private NavalBurst() {}

	public static void he(ServerLevel level, @Nullable Entity source, Position pos) {
		at(level, source, pos, TaovHeBlast.NAVAL_HE_POWER, WeaponSpectacle.LARGE, AiCombatMass.NAVAL_HE_FRACTION);
	}

	public static void apCabin(ServerLevel level, @Nullable Entity source, Position pos) {
		at(level, source, pos, AP_BURST_POWER, WeaponSpectacle.LARGE, AiCombatMass.NAVAL_CANNON_FRACTION);
	}

	public static void shatter(ServerLevel level, @Nullable Entity source, Position pos) {
		if (level == null || pos == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return;
		}
		Vec3 at = com.yourname.radaraddon.destruction.BlastWorldPoint.worldOrNull(level, new Vec3(pos.x(), pos.y(), pos.z()));
		if (at == null) return;
		WeaponSpectacle.broadcast(level, at.x, at.y, at.z, WeaponSpectacle.SMALL, 4.0F);
		com.yourname.radaraddon.destruction.WeaponDestruction.withEntityDamage(level, source, at.x, at.y, at.z, 4.0F);
	}

	public static void at(ServerLevel level, @Nullable Entity source, Position pos,
			float power, byte kind, double aiFraction) {
		if (level == null || pos == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return;
		}
		if (!Double.isFinite(pos.x()) || !Double.isFinite(pos.y()) || !Double.isFinite(pos.z())) {
			return;
		}
		Vec3 at = com.yourname.radaraddon.destruction.BlastWorldPoint.worldOrNull(level, new Vec3(pos.x(), pos.y(), pos.z()));
		if (source != null && !com.yourname.radaraddon.destruction.WeaponDestruction.beginTerminal(source,at,power)) return;
		if (at == null) return;
		WeaponSpectacle.broadcast(level, at.x, at.y, at.z, kind, power, false);
		float pitch = 0.97F + level.random.nextFloat() * 0.06F;
		level.playSound(null, at.x, at.y, at.z, ModSounds.NAVAL_SHELL_EXPLODE_NEAR.get(),
				SoundSource.WEATHER, 1.0F, pitch);
		level.playSound(null, at.x, at.y, at.z, ModSounds.NAVAL_SHELL_EXPLODE_FAR.get(),
				SoundSource.WEATHER, 0.75F, pitch);
		Vec3 impulse = source != null ? source.getDeltaMovement() : new Vec3(0.0, -1.0, 0.0);
		long shipId = AgmVsBlastHelper.targetShipId(source);
		AgmVsBlastHelper.sphereBlast(level, source, at, power, shipId, impulse, false);
        com.yourname.radaraddon.destruction.WeaponDestruction.withEntityDamage(level, source, at.x, at.y, at.z, power);
		AiCombatMass.onPercent(level, at.x, at.y, at.z, source, shipId, aiFraction);
	}
}
