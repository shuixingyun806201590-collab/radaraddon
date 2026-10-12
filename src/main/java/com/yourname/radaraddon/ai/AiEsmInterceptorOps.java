package com.yourname.radaraddon.ai;

import com.yourname.radaraddon.aps.ApsInterceptorGuidance;
import com.yourname.radaraddon.bread.entity.PortableantimissilemissiletansheEntity;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModSounds;
import com.yourname.radaraddon.bread.procedures.RackVsLaunch;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * AI ESM 从本块世界坐标发射便携拦截弹。不扫整船、不 getBlockEntity。
 */
public final class AiEsmInterceptorOps {

	private AiEsmInterceptorOps() {}

	public static boolean fire(ServerLevel level, BlockPos esmPos, Entity threat) {
		if (level == null || esmPos == null || threat == null) return false;
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) return false;
		if (!ApsInterceptorGuidance.isValidThreat(threat)) return false;

		Vec3 spawn = VsShipCache.getRadarWorldPos(level, esmPos).add(0.0, 2.4, 0.0);
		PortableantimissilemissiletansheEntity arrow =
				new PortableantimissilemissiletansheEntity(
						MianbaosModernwarfareModEntities.PORTABLEANTIMISSILEMISSILETANSHE.get(),
						spawn.x, spawn.y, spawn.z, level);
		Vec3 to = threat.position().subtract(spawn);
		Vec3 horiz = new Vec3(to.x, 0.0, to.z);
		double hlen = horiz.length();
		Vec3 shootDir;
		if (hlen < 1e-4) {
			shootDir = new Vec3(0.0, 1.0, 0.0);
		} else {
			double cy = Math.min(0.62, Math.max(0.32, 0.38 + Math.max(0.0, to.y) / Math.max(80.0, to.length()) * 0.35));
			Vec3 h = horiz.scale(1.0 / hlen);
			double hw = Math.sqrt(Math.max(0.08, 1.0 - cy * cy));
			shootDir = new Vec3(h.x * hw, cy, h.z * hw);
			double slen = shootDir.length();
			if (slen > 1e-6) shootDir = shootDir.scale(1.0 / slen);
		}
		arrow.shoot(shootDir.x, shootDir.y, shootDir.z, 2.4f, 0.4f);
		arrow.setSilent(true);
		arrow.setBaseDamage(5);
		arrow.setKnockback(1);
		ApsInterceptorGuidance.tagLock(arrow, threat);
		RackVsLaunch.stampShipVelocityBeforeSpawn(arrow, level, esmPos);
		level.addFreshEntity(arrow);

		level.playSound(null, esmPos, MianbaosModernwarfareModSounds.APS_FIRE.get(),
				SoundSource.BLOCKS, 3.0f, 1.05f);
		level.playSound(null, esmPos, MianbaosModernwarfareModSounds.MISSILELAUNCH.get(),
				SoundSource.BLOCKS, 4.0f, 0.9f);
		return true;
	}
}
