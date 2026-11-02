package com.yourname.radaraddon.ai.ground;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.ground.tac.GroundSight;
import com.yourname.radaraddon.ai.ground.tac.GroundSmokeField;
import com.yourname.radaraddon.ai.ground.tac.GroundTacRules;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Map;

/**
 * GV-11 游戏侧烟幕：每个世界一份 {@link GroundSmokeField}（所有地面 AI 的视线都经 {@code GroundSmokeSight} 被它挡住），抛烟时发射音效 +
 * 爆开的烟团，之后每 {@link #EMIT_EVERY} 刻在每个活着的烟球里补 {@code CAMPFIRE_COSY_SMOKE}（长寿命粒子）让玩家看见那堵墙；粒子对 256 m
 * 内的玩家逐个发（{@code overrideLimiter}：普通 sendParticles 只发 32 m 内，坦克交战距离 250 m 看不见）。只是视觉 + AI 视线：不挡玩家 /
 * 其他模组的瞄准。服务端主线程；停服清空。顶层类。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class GroundSmokeWorld {
	static final int EMIT_EVERY = 6;
	static final double VIEW_RANGE = 256.0;
	private static final Map<ServerLevel, GroundSmokeField> FIELDS = new HashMap<>();

	private GroundSmokeWorld() {
	}

	/** This world's field, its clock set to the world's game time. */
	public static GroundSmokeField field(ServerLevel level) {
		GroundSmokeField f = FIELDS.get(level);
		if (f == null) {
			f = new GroundSmokeField();
			FIELDS.put(level, f);
		}
		f.setTick(level.getGameTime());
		return f;
	}

	/** Throws a screen from a hull at (x, z) (ground {@code groundY}) toward nav heading {@code heading}: field + launch FX. */
	public static void screen(ServerLevel level, GroundSight sight, double x, double groundY, double z, double heading, GroundTacRules rules) {
		GroundSmokeField f = field(level);
		f.screen(sight, x, groundY, z, heading, rules);
		level.playSound(null, x, groundY + 2.5, z, SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.HOSTILE, 3.0F, 0.6F);
		for (int i = 0; i < f.count(); i++) {
			if (f.until(i) < f.now + rules.smokeLife - 1) continue;   // only the puffs just laid
			burst(level, f.x(i), f.y(i), f.z(i), f.radius(i), 40);
		}
	}

	@SubscribeEvent
	public static void onServerTick(TickEvent.ServerTickEvent event) {
		if (event.phase != TickEvent.Phase.END || FIELDS.isEmpty()) return;
		for (Map.Entry<ServerLevel, GroundSmokeField> e : FIELDS.entrySet()) {
			ServerLevel level = e.getKey();
			GroundSmokeField f = e.getValue();
			long now = level.getGameTime();
			f.setTick(now);
			if (now % EMIT_EVERY != 0 || f.live() == 0) continue;
			for (int i = 0; i < f.count(); i++) {
				if (f.until(i) < now) continue;
				// thinning out over the last 5 s
				long left = f.until(i) - now;
				int n = left > 100 ? 10 : (int) Math.max(2, left / 10);
				burst(level, f.x(i), f.y(i), f.z(i), f.radius(i), n);
			}
		}
	}

	private static void burst(ServerLevel level, double x, double y, double z, double r, int n) {
		double s = r * 0.45;
		for (ServerPlayer p : level.players()) {
			if (p.distanceToSqr(x, y, z) > VIEW_RANGE * VIEW_RANGE) continue;
			level.sendParticles(p, ParticleTypes.CAMPFIRE_COSY_SMOKE, true, x, y, z, n, s, s * 0.6, s, 0.004);
			level.sendParticles(p, ParticleTypes.LARGE_SMOKE, true, x, y - r * 0.3, z, Math.max(1, n / 3), s, s * 0.3, s, 0.01);
		}
	}

	@SubscribeEvent
	public static void onServerStopped(ServerStoppedEvent event) {
		FIELDS.clear();
	}
}
