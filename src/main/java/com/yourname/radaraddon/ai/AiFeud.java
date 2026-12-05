package com.yourname.radaraddon.ai;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.world.phys.Vec3;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;

/**
 * Short-lived hostility between chosen AI ships (user 10-25: "改成指令短时间让他们有仇恨"), set by {@code /radar_ai feud}
 * ({@link AiFeudCommands}). While a pair is active every hostility gate that would call the two friends (same TAOV team,
 * IFF registry, noxes pairing) treats them as enemies; with no feud every gate decides exactly as before. A feud ends when it
 * expires, when either ship stays unloaded for {@link #MISSING_CHECKS} checks, or when TAOV puts another blueprint on a hull.
 * Top-level class; no lambdas on the tick path.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class AiFeud {
	/** Default length 5 min (user 10-25: "最好改成默认5分钟"; 60 s ended mid-fight). */
	public static final int DEFAULT_SECONDS = 300, MAX_SECONDS = 3600, MAX_PAIRS = 32;
	static final int CHECK_EVERY = 20, MISSING_CHECKS = 3;

	private static volatile AiFeudPair[] pairs = new AiFeudPair[0];

	private AiFeud() {
	}

	/** True while a and b (either order) have a live feud in this level. Cheap when no feud exists. */
	public static boolean active(ServerLevel level, long a, long b) {
		AiFeudPair[] p = pairs;
		if (p.length == 0 || level == null || a <= 0L || b <= 0L || a == b) return false;
		long now = level.getGameTime();
		for (AiFeudPair f : p) {
			if (f.matches(a, b) && now < f.until && f.dimension == level.dimension()) return true;
		}
		return false;
	}

	/** The other ship of this ship's newest live feud in this level, 0 when it has none. */
	public static long peer(ServerLevel level, long id) {
		AiFeudPair[] p = pairs;
		if (p.length == 0 || level == null || id <= 0L) return 0L;
		long now = level.getGameTime();
		for (int i = p.length - 1; i >= 0; i--) {
			AiFeudPair f = p[i];
			long o = f.other(id);
			if (o != 0L && now < f.until && f.dimension == level.dimension()) return o;
		}
		return 0L;
	}

	/** Explicit operator-selected duel, server-only identity for this pairing. */
	public static AiFeudPair forShip(ServerLevel level, long id) {
		AiFeudPair[] current = pairs;
		for (int i = current.length - 1; i >= 0; i--) {
			AiFeudPair pair = current[i];
			if (pair.dimension == level.dimension() && level.getGameTime() < pair.until && pair.other(id) > 0)
				return pair;
		}
		return null;
	}

	/** Starts (or restarts) the feud of a and b for seconds; null when refused (reason in why[0]). */
	public static synchronized AiFeudPair start(ServerLevel level, long a, long b, int seconds, String[] why) {
		if (level == null || a <= 0L || b <= 0L || a == b) {
			why[0] = "两艘船 id 必须不同且大于 0";
			return null;
		}
		Object sa = VsPhysics.loadedShipById(level, a), sb = VsPhysics.loadedShipById(level, b);
		if (sa == null || sb == null) {
			why[0] = "本维度没有已加载的船 " + (sa == null ? a : b);
			return null;
		}
		int secs = Math.max(1, Math.min(MAX_SECONDS, seconds));
		List<AiFeudPair> next = new ArrayList<>();
		for (AiFeudPair f : pairs) {
			if (!f.matches(a, b)) next.add(f);
		}
		if (next.size() >= MAX_PAIRS) {
			why[0] = "仇恨对已达上限 " + MAX_PAIRS + "，先 /radar_ai feud clear";
			return null;
		}
		Vec3 posA = VsPhysics.worldPos(sa), posB = VsPhysics.worldPos(sb);
		Vec3 center = posA == null || posB == null ? null : posA.lerp(posB, 0.5);
		if (center != null && !(Double.isFinite(center.x) && Double.isFinite(center.y) && Double.isFinite(center.z))) center = null;
		AiFeudPair f = new AiFeudPair(a, b, level.dimension(), level.getGameTime() + secs * 20L,
				AiInfoName.of(sa), AiInfoName.of(sb), center);
		next.add(f);
		pairs = next.toArray(new AiFeudPair[0]);
		com.yourname.radaraddon.ai.distant.CombatRetention.refresh(level, a);
		com.yourname.radaraddon.ai.distant.CombatRetention.refresh(level, b);
		RadarAddonMod.LOGGER.info("AI feud started: {} for {} s", f.label(), secs);
		return f;
	}

	public static synchronized int clear() {
		int n = pairs.length;
		pairs = new AiFeudPair[0];
		if (n > 0) RadarAddonMod.LOGGER.info("AI feud: {} pair(s) cleared by command", n);
		return n;
	}

	/** Live feuds, one line each with the seconds left (for /radar_ai feud list). */
	public static List<String> describe(MinecraftServer server) {
		List<String> out = new ArrayList<>();
		for (AiFeudPair f : pairs) {
			ServerLevel l = server == null ? null : server.getLevel(f.dimension);
			long left = l == null ? 0L : Math.max(0L, (f.until - l.getGameTime()) / 20L);
			out.add(f.label() + "  剩 " + left + " 秒  " + f.dimension.location());
		}
		return out;
	}

	@SubscribeEvent
	public static void onServerTick(TickEvent.ServerTickEvent e) {
		if (e.phase != TickEvent.Phase.END || pairs.length == 0 || e.getServer().getTickCount() % CHECK_EVERY != 0) return;
		expire(e.getServer());
	}

	private static synchronized void expire(MinecraftServer server) {
		AiFeudPair[] p = pairs;
		List<AiFeudPair> keep = new ArrayList<>(p.length);
		for (AiFeudPair f : p) {
			String end = endReason(server, f);
			if (end == null) {
				ServerLevel level = server.getLevel(f.dimension);
				com.yourname.radaraddon.ai.distant.CombatRetention.refresh(level, f.a);
				com.yourname.radaraddon.ai.distant.CombatRetention.refresh(level, f.b);
				keep.add(f);
			} else {
				RadarAddonMod.LOGGER.info("AI feud ended ({}): {}", end, f.label());
			}
		}
		if (keep.size() != p.length) pairs = keep.toArray(new AiFeudPair[0]);
	}

	private static String endReason(MinecraftServer server, AiFeudPair f) {
		ServerLevel l = server.getLevel(f.dimension);
		if (l == null) return "dimension gone";
		if (l.getGameTime() >= f.until) return "expired";
		Object sa = VsPhysics.loadedShipById(l, f.a), sb = VsPhysics.loadedShipById(l, f.b);
		if (sa == null || sb == null) {
			f.missing++;
			return f.missing >= MISSING_CHECKS ? "ship " + (sa == null ? f.a : f.b) + " gone" : null;
		}
		f.missing = 0;
		if (renamed(f.nameA, AiInfoName.of(sa)) || renamed(f.nameB, AiInfoName.of(sb))) return "TAOV put another blueprint on a hull";
		return null;
	}

	private static boolean renamed(String was, String now) {
		return !was.isEmpty() && !now.isEmpty() && !was.equals(now);
	}

	@SubscribeEvent
	public static void onStopped(ServerStoppedEvent e) {
		pairs = new AiFeudPair[0];
	}
}
