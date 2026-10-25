package com.yourname.radaraddon.ai.tac;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.AiInfoName;
import com.yourname.radaraddon.compat.taov.TaovAirFlightBridge;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Flies the {@link GaRoster} aircraft once a tick in their own dimension (GA-1), as TacDriver does for the tactical AI: every SCAN ticks
 * named hulls and hulls of a listed blueprint that are eligible join, the rest go back to TAOV / their old brain. Eligible = TacDriver's
 * rules (loaded, writable ai_flight, not a campaign unit, raid or pooled hull) and not flown by the tactical AI. Top-level class.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class GaDriver {
	static final long SCAN = 40;
	private static final Map<Long, GaPilot> PILOTS = new HashMap<>();
	private static final Map<Long, String> WORLD = new HashMap<>();

	private GaDriver() {
	}

	@SubscribeEvent
	public static void onLevelTick(TickEvent.LevelTickEvent e) {
		if (e.phase != TickEvent.Phase.END || !(e.level instanceof ServerLevel l)) return;
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(l)) return;
		if (!GaRoster.anyWanted() && PILOTS.isEmpty()) return;
		String world = TaovAirFlightBridge.worldKey(l);
		if (l.getGameTime() % SCAN == 0) enrol(l, world);
		for (Iterator<Map.Entry<Long, GaPilot>> it = PILOTS.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<Long, GaPilot> row = it.next();
			long sid = row.getKey();
			if (!world.equals(WORLD.get(sid))) continue;
			Object ship = VsPhysics.shipById(l, sid);
			if (ship == null || !VS2ReflectionHelper.isShipInDimension(ship, l)) {
				row.getValue().release(l, null, "船不在");
				GaRoster.activate(sid, false);
				WORLD.remove(sid);
				it.remove();
				continue;
			}
			row.getValue().tick(l, ship);
		}
	}

	/** Why this hull may not be flown by the ground-attack AI, or null when it may. */
	public static String refusal(ServerLevel l, Object ship, long sid) {
		if (TacRoster.tacActive(sid)) return "战术 AI 在飞";
		if (HeliRoster.flies(sid)) return "攻击直升机 AI 在飞";
		return TacDriver.eligible(l, ship, sid);
	}

	static void enrol(ServerLevel l, String world) {
		for (Object ship : VS2ReflectionHelper.getAllShips(l)) {
			long sid = VS2ReflectionHelper.getShipId(ship);
			if (sid <= 0L || !VS2ReflectionHelper.isShipInDimension(ship, l)) continue;
			boolean have = PILOTS.containsKey(sid);
			boolean want = GaRoster.named(sid) || GaRoster.listed(AiInfoName.of(ship));
			if (want && !have && refusal(l, ship, sid) == null) {
				PILOTS.put(sid, new GaPilot(sid, GaRoster.heavy(AiInfoName.of(ship)), GaRoster.jdam(AiInfoName.of(ship))));
				WORLD.put(sid, world);
				GaRoster.activate(sid, true);
				RadarAddonMod.LOGGER.info("Ground-attack AI takes ship {} ({})", sid, AiInfoName.of(ship));
			} else if (have && world.equals(WORLD.get(sid)) && (!want || refusal(l, ship, sid) != null)) {
				drop(l, sid, ship, want ? refusal(l, ship, sid) : "已从名单移除");
			}
		}
	}

	static void drop(ServerLevel l, long sid, Object ship, String why) {
		GaPilot p = PILOTS.remove(sid);
		if (p != null) p.release(l, ship, why);
		WORLD.remove(sid);
		GaRoster.activate(sid, false);
	}

	/** /radar_ai strike on: name the hull and start now; returns the refusal (the name is kept) or null. */
	public static String start(ServerLevel l, long sid) {
		GaRoster.name(sid, true);
		Object ship = VsPhysics.shipById(l, sid);
		String no = refusal(l, ship, sid);
		if (no != null || PILOTS.containsKey(sid)) return no;
		PILOTS.put(sid, new GaPilot(sid, GaRoster.heavy(AiInfoName.of(ship)), GaRoster.jdam(AiInfoName.of(ship))));
		WORLD.put(sid, TaovAirFlightBridge.worldKey(l));
		GaRoster.activate(sid, true);
		return null;
	}

	public static void stop(ServerLevel l, long sid) {
		drop(l, sid, VsPhysics.shipById(l, sid), "指令关闭");
	}

	public static GaPilot pilot(long sid) {
		return PILOTS.get(sid);
	}

	@SubscribeEvent
	public static void onStop(ServerStoppingEvent e) {
		PILOTS.clear();
		WORLD.clear();
		GaRoster.reset();
	}
}
