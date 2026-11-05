package com.yourname.radaraddon.munitions.big_cannon;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.bread.procedures.AgmVsBlastHelper;
import com.yourname.radaraddon.cannon.naval.NavalGunFx;
import com.yourname.radaraddon.cannon.naval.NavalGunFxKinds;
import com.yourname.radaraddon.destruction.BlastWorldPoint;
import com.yourname.radaraddon.destruction.TaggedBlastTrace;
import com.yourname.radaraddon.destruction.WeaponDestruction;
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

import java.util.Locale;

/**
 * 巨炮弹（HE / AP 舱内爆 / AP 碎裂）的唯一终端入口。顶层类，禁止内部类型。
 * <p>
 * 一发弹在这里只做一次：领地/本舰否决（beginTerminal）→ 演出 + 爆音 → {@code WeaponDestruction.withEntityDamage}
 * （方块破坏与实体伤害各一次）→ AI 扣血一次 → 附近船冲量一次。旧 NavalBurst 的 sphereBlast（highExplosive）
 * + withEntityDamage 双提交、以及 punchShip 与 splashNearbyShips 对目标船的双冲量都已删除。
 * 每发记一个标签，破坏任务结束时 {@link TaggedBlastTrace} 打一行坑体积（破坏格数），便于实测。
 */
public final class NavalWarhead {

	private NavalWarhead() {}

	/** @return true 表示本发已经提交（被否决、没有世界坐标、重复调用都是 false） */
	public static boolean detonate(ServerLevel level, @Nullable Entity source, Position pos, NavalWarheadKind kind) {
		if (level == null || pos == null || kind == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return false;
		}
		if (!Double.isFinite(pos.x()) || !Double.isFinite(pos.y()) || !Double.isFinite(pos.z())) {
			return false;
		}
		Vec3 at = BlastWorldPoint.worldOrNull(level, new Vec3(pos.x(), pos.y(), pos.z()));
		if (source != null && !WeaponDestruction.beginTerminal(source, at, kind.power)) {
			return false;
		}
		if (at == null) {
			com.yourname.radaraddon.destruction.TerminalDiag.declined(source, "naval_shell_no_world_point", null);
			return false;
		}
		// 响档（HE / 舱内爆）用巨炮专用近远两层爆音，关掉通用演出音层（视觉、伤害、击退不变）；碎裂小爆照旧。
		WeaponSpectacle.broadcast(level, at.x, at.y, at.z, kind.spectacle, kind.power, !kind.loud);
		if (kind.loud) {
			float pitch = 0.97F + level.random.nextFloat() * 0.06F;
			level.playSound(null, at.x, at.y, at.z, ModSounds.NAVAL_SHELL_EXPLODE_NEAR.get(),
					SoundSource.WEATHER, 1.0F, pitch);
			level.playSound(null, at.x, at.y, at.z, ModSounds.NAVAL_SHELL_EXPLODE_FAR.get(),
					SoundSource.WEATHER, 0.75F, pitch);
		}
		if (source != null) {
			TaggedBlastTrace.tag(WeaponDestruction.mainBlastId(source.getUUID()), "naval-" + kind.name());
		}
		boolean submitted = WeaponDestruction.withEntityDamage(level, source, at.x, at.y, at.z, kind.power);
		NavalGunFx.send(level, kind == NavalWarheadKind.HE ? NavalGunFxKinds.IMPACT_HE
				: kind == NavalWarheadKind.AP_CABIN ? NavalGunFxKinds.IMPACT_AP : NavalGunFxKinds.SPARK_AP,
				at, source != null ? source.getDeltaMovement() : null, kind.power);
		if (kind.aiFraction > 0.0) {
			AiCombatMass.onPercent(level, at.x, at.y, at.z, source,
					AgmVsBlastHelper.targetShipId(source), kind.aiFraction);
		}
		Vec3 impulse = source != null ? source.getDeltaMovement() : new Vec3(0.0, -1.0, 0.0);
		TaovHeBlast.splashNearbyShips(level, source, at, kind.power, impulse, false);
		if (NavalWarheadTraceLog.enabled()) {
			RadarAddonMod.LOGGER.info(String.format(Locale.ROOT,
					"[naval-warhead] %s power=%.1f at %.1f %.1f %.1f submitted=%s",
					kind.name(), kind.power, at.x, at.y, at.z, submitted));
		}
		return submitted;
	}
}
