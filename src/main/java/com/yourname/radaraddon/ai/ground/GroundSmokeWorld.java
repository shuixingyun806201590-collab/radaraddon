package com.yourname.radaraddon.ai.ground;

import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.ground.tac.GroundSight;
import com.yourname.radaraddon.ai.ground.tac.GroundTacRules;
import com.yourname.radaraddon.bread.entity.SmokelauncherammogoEntity;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModSounds;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.projectile.AbstractArrow;

/**
 * GV-11 游戏侧烟幕：发射模组自己的烟雾弹（用户 11-02："烟雾弹使用我们 mod 里面有的抛射烟雾弹"）——{@link SmokelauncherammogoEntity}，
 * 与烟雾弹发射器 / {@code AiMissileShip} 同一种弹：撞地（或 {@code ai_smoke_life} 到点）炸开 → 烟云实体 → {@code OpticalObscurants} 登记
 * 光学烟体（半径 8、寿命 320 刻），坦克的视线经 {@link GroundOpticalSight} 读同一个烟场（玩家的烟、别的 AI 的烟一样挡）。
 * 一次齐射 {@code smokePuffs} 发，落点 = 车前 {@code smokeDist} 朝威胁、横向 {@code smokeSpacing}；炮塔顶上方出膛、15° 仰角，初速按 MC 箭矢
 * 弹道（每刻位移 += 速度，速度 ×0.99，竖直 −0.05）二分求到落点；弹记发射船（穿过本车不炸）。服务端主线程。顶层类，无静态状态。
 */
public final class GroundSmokeWorld {
	static final double PITCH = Math.toRadians(15.0);
	static final float INACCURACY = 0.6F;

	private GroundSmokeWorld() {
	}

	/**
	 * Throws one salvo from a hull at (x, z) (hull top {@code topY}, ground {@code groundY}) toward nav heading {@code heading}.
	 * @return grenades launched
	 */
	public static int launch(ServerLevel level, long shipId, GroundSight sight, double x, double topY, double groundY, double z, double heading, GroundTacRules rules) {
		double fx = Math.sin(heading), fz = Math.cos(heading), rx = fz, rz = -fx;
		double mx = x + fx * 2.0, my = topY + 0.6, mz = z + fz * 2.0;
		int k = Math.max(1, rules.smokePuffs), n = 0;
		level.playSound(null, mx, my, mz, MianbaosModernwarfareModSounds.SMOKELAUNCHER.get(), SoundSource.HOSTILE, 4.0F, 1.0F);
		for (int i = 0; i < k; i++) {
			double off = (i - (k - 1) * 0.5) * rules.smokeSpacing;
			double tx = x + fx * rules.smokeDist + rx * off, tz = z + fz * rules.smokeDist + rz * off;
			double g = sight == null ? Double.NaN : sight.ground(tx, tz);
			if (Double.isNaN(g)) g = groundY;
			double hx = tx - mx, hz = tz - mz, d = Math.hypot(hx, hz);
			if (d < 1.0) continue;
			double[] sol = solve(d, g + 0.5 - my);
			double dirX = hx / d * Math.cos(PITCH), dirY = Math.sin(PITCH), dirZ = hz / d * Math.cos(PITCH);
			try {
				AbstractArrow grenade = new SmokelauncherammogoEntity(MianbaosModernwarfareModEntities.SMOKELAUNCHERAMMOGO.get(), level);
				grenade.setBaseDamage(0);
				grenade.setKnockback(0);
				grenade.setSilent(true);
				grenade.pickup = AbstractArrow.Pickup.DISALLOWED;
				grenade.setPos(mx, my, mz);
				grenade.getPersistentData().putLong(BreadMissileVsSafety.NBT_LAUNCH_SHIP, shipId);   // passes through its own hull
				BreadMissileVsSafety.rememberLaunchContext(grenade);
				grenade.shoot(dirX, dirY, dirZ, (float) sol[0], INACCURACY);
				// burst at the aim point even when nothing is hit (the fuse caps at 25 ticks unless ai_smoke_life > 25)
				grenade.getPersistentData().putInt("ai_smoke_life", (int) Math.max(26, Math.min(120, sol[1] + 2)));
				BreadMissileVsSafety.applyLaunchInertiaNow(grenade);
				if (level.addFreshEntity(grenade)) n++;
			} catch (Throwable t) {
				RadarAddonMod.LOGGER.warn("[GV-11] tank ship {}: smoke grenade not launched: {}", shipId, t.toString());
			}
		}
		return n;
	}

	/**
	 * Launch speed (blocks / tick) at {@link #PITCH} that lands {@code dist} m out when the landing point is {@code dy} m relative to the
	 * muzzle, and the flight time (ticks): MC arrow steps (position += v; v ×= 0.99; v.y −= 0.05), bisection on the speed.
	 */
	static double[] solve(double dist, double dy) {
		double lo = 0.3, hi = 4.0, ticks = 0;
		for (int it = 0; it < 30; it++) {
			double s = 0.5 * (lo + hi);
			double[] r = range(s, dy);
			if (r[0] < dist) lo = s;
			else hi = s;
			ticks = r[1];
		}
		return new double[] {0.5 * (lo + hi), ticks};
	}

	/** Horizontal distance and ticks until the arrow comes down to {@code dy} (or 200 ticks). */
	static double[] range(double speed, double dy) {
		double vx = speed * Math.cos(PITCH), vy = speed * Math.sin(PITCH), x = 0.0, y = 0.0;
		for (int t = 1; t <= 200; t++) {
			x += vx;
			y += vy;
			vx *= 0.99;
			vy = vy * 0.99 - 0.05;
			if (vy < 0.0 && y <= dy) return new double[] {x, t};
		}
		return new double[] {x, 200};
	}
}
