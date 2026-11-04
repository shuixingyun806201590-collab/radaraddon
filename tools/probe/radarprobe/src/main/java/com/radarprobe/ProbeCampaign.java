package com.radarprobe;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.server.ServerLifecycleHooks;

/**
 * CS-1 (1.1.7, user 11-04 "反舰武器远距离打不中"): Early Warning's CampaignCombat.adopt turns a real missile aimed at a
 * VIRTUAL campaign unit into a logical shot and discards the entity (11-04: 110/195 RGM-84 and 122/260 Kh-32 vanished at
 * age 0-1), so the probe saw nothing after launch. Here every logical shot in CampaignCombat.shots(overworld) is followed
 * each tick: distance to its target unit's (virtual) position, the unit's HP, blind / missed counters; when the shot leaves
 * the collection one campaign_shot line: HIT (unit HP dropped or destroyed) / NEAR (within 20) / BLIND / MISSED_PASS /
 * NEVER_CLOSED / GONE. Read only (reflection, fields read, nothing written).
 */
public final class ProbeCampaign {
	public static volatile boolean on = true;
	static final double NEAR = 20.0;
	private static volatile boolean resolved;
	private static Method shots, unit;
	private static Field sId, sTarget, sSource, sAge, sPos, sEnded, sBlind, sMissed, sShell, sImpactPending;
	private static Field uPos, uHp, uKind, uDestroyed, uRepresentation;
	private static final Map<UUID, ProbeCampaignTrack> SEEN = new HashMap<>();

	private ProbeCampaign() {}

	private static synchronized boolean resolve() {
		if (resolved) return shots != null;
		resolved = true;
		try {
			ClassLoader cl = ModList.get().getModContainerById("radaraddon").map(c -> c.getMod().getClass().getClassLoader()).orElse(null);
			if (cl == null) return false;
			Class<?> combat = Class.forName("com.yourname.radaraddon.campaign.CampaignCombat", true, cl);
			Class<?> runtime = Class.forName("com.yourname.radaraddon.campaign.CampaignRuntime", true, cl);
			Class<?> shot = Class.forName("com.yourname.radaraddon.campaign.CampaignShot", true, cl);
			Class<?> u = Class.forName("com.yourname.radaraddon.campaign.CampaignUnit", true, cl);
			unit = runtime.getMethod("unit", ServerLevel.class, long.class);
			sId = shot.getField("id"); sTarget = shot.getField("target"); sSource = shot.getField("source"); sAge = shot.getField("age");
			sPos = shot.getField("pos"); sEnded = shot.getField("ended"); sShell = shot.getField("shell");
			sBlind = opt(shot, "blind"); sMissed = opt(shot, "missed"); sImpactPending = opt(shot, "impactPending");
			uPos = u.getField("pos"); uHp = u.getField("hp"); uKind = u.getField("kind"); uDestroyed = opt(u, "destroyed"); uRepresentation = opt(u, "representation");
			shots = combat.getMethod("shots", ServerLevel.class);
			return true;
		} catch (Throwable t) {
			shots = null;
			RadarProbe.LOGGER.warn("[radarprobe] campaign shot watch off: {}", t.toString());
			ProbeWriter.emit(Json.of("campaign_watch_off").s("why", t.toString()));
			return false;
		}
	}

	private static Field opt(Class<?> c, String n) {
		try { return c.getField(n); } catch (Throwable t) { return null; }
	}

	static void tick(long tick) {
		if (!on || !ProbeConfig.enabled) return;
		MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
		ServerLevel level = server == null ? null : server.overworld();
		if (level == null || !resolve()) return;
		Collection<?> all;
		try {
			Object o = shots.invoke(null, level);
			if (!(o instanceof Collection<?> c)) return;
			all = new java.util.ArrayList<>(c);
		} catch (Throwable t) {
			return;
		}
		Set<UUID> live = new HashSet<>();
		for (Object s : all) {
			try {
				UUID id = (UUID) sId.get(s);
				if (id == null) continue;
				live.add(id);
				ProbeCampaignTrack tr = SEEN.get(id);
				long target = sTarget.getLong(s);
				Vec3 pos = (Vec3) sPos.get(s);
				if (tr == null) {
					if (SEEN.size() >= 512) continue;
					tr = new ProbeCampaignTrack(id, tick);
					Object shell = sShell.get(s);
					tr.type = shell instanceof Entity e ? ProbeEvents.typeId(e) : "?";
					tr.source = sSource.getLong(s);
					tr.firstAge = sAge.getLong(s);
					tr.firstPos = pos;
					SEEN.put(id, tr);
				}
				tr.target = target;
				tr.age = sAge.getLong(s);
				tr.lastPos = pos;
				tr.lastTick = tick;
				if (sEnded.getBoolean(s)) tr.endedSeen = true;
				if (sBlind != null) tr.blindMax = Math.max(tr.blindMax, sBlind.getInt(s));
				if (sMissed != null && sMissed.getLong(s) >= 0) tr.missedAge = sMissed.getLong(s);
				if (sImpactPending != null && sImpactPending.getBoolean(s)) tr.impactPending = true;
				Object u = target == 0L ? null : unit.invoke(null, level, target);
				if (u != null) {
					Vec3 up = (Vec3) uPos.get(u);
					double hp = uHp.getDouble(u);
					if (!Double.isFinite(tr.hpFirst)) { tr.hpFirst = hp; tr.unitKind = String.valueOf(uKind.get(u)); }
					tr.hpLast = hp;
					if (uDestroyed != null && uDestroyed.getBoolean(u)) tr.destroyed = true;
					if (uRepresentation != null) tr.representation = String.valueOf(uRepresentation.get(u));
					if (up != null && pos != null) {
						double d = pos.distanceTo(up);
						if (!Double.isFinite(tr.startDist)) tr.startDist = d;
						if (d < tr.minDist) { tr.minDist = d; tr.minAge = tr.age; }
						tr.endDist = d;
					}
				} else if (tr.hpFirst == tr.hpFirst) {
					tr.unitGone = true;
				}
			} catch (Throwable ignored) {
				// one bad shot must not stop the rest
			}
		}
		for (Iterator<Map.Entry<UUID, ProbeCampaignTrack>> it = SEEN.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<UUID, ProbeCampaignTrack> en = it.next();
			if (live.contains(en.getKey())) continue;
			it.remove();
			report(en.getValue());
		}
	}

	static String classify(ProbeCampaignTrack t) {
		if (t.destroyed || (Double.isFinite(t.hpFirst) && t.hpLast < t.hpFirst - 1.0e-6)) return "HIT";
		if (t.minDist <= NEAR) return "NEAR";
		if (t.unitGone) return "TARGET_GONE";
		if (t.blindMax >= 60) return "BLIND";
		if (t.missedAge >= 0) return "MISSED_PASS";
		if (Double.isFinite(t.startDist) && t.minDist > t.startDist - 10.0) return "NEVER_CLOSED";
		return "GONE";
	}

	static void report(ProbeCampaignTrack t) {
		Json j = Json.of("campaign_shot").n("t", ProbeEvents.tick).s("type", t.type).s("uuid", t.id.toString()).s("result", classify(t))
				.n("target", t.target).s("unitKind", t.unitKind).s("representation", t.representation).n("source", t.source)
				.n("firstAge", t.firstAge).n("endAge", t.age).d("startDist", r(t.startDist))
				.d("minDist", t.minDist == Double.MAX_VALUE ? Double.NaN : r(t.minDist)).n("minAge", t.minAge).d("endDist", r(t.endDist))
				.d("hpFirst", t.hpFirst).d("hpLast", t.hpLast).bool("destroyed", t.destroyed).bool("unitGone", t.unitGone)
				.n("blindMax", t.blindMax).n("missedAge", t.missedAge).bool("impactPending", t.impactPending).bool("endedSeen", t.endedSeen);
		if (t.lastPos != null) j.xyz("lastPos", t.lastPos.x, t.lastPos.y, t.lastPos.z);
		ProbeWriter.emit(j);
	}

	static void flush() {
		for (ProbeCampaignTrack t : SEEN.values()) report(t);
		SEEN.clear();
	}

	private static double r(double v) {
		return Double.isFinite(v) ? Math.round(v * 10.0) / 10.0 : v;
	}
}
