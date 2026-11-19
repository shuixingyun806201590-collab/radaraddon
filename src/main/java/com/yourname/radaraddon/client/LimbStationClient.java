package com.yourname.radaraddon.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.limb.LimbHelmetItem;
import com.yourname.radaraddon.limb.LimbStationRules;
import com.yourname.radaraddon.limb.LimbStationStatePacket;
import com.yourname.radaraddon.limb.LimbTentacleWheel;
import com.yourname.radaraddon.vs2.VsPhysics;
import javax.annotation.Nullable;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * LIMB-11 (client): the control helmet's view of its station - the last state the server sent (LimbStationStatePacket,
 * held LimbStationRules#FRESH_MS) and, while linked, what the crosshair is on (every client tick, past the station's own
 * ship: LimbTentacleClient#aim). The HUD and the keys read it. Top-level class.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class LimbStationClient {
	@Nullable
	private static LimbStationStatePacket state;
	private static long stateAt;
	@Nullable
	private static LimbAimHit aim;

	private LimbStationClient() {}

	/** The server's state (LimbStationStatePacket#handle, client thread). */
	public static void accept(LimbStationStatePacket m) {
		state = m;
		stateAt = Util.getMillis();
	}

	/** LIMB-13: the station's tactical view the server sent while its screen is open (LimbStationViewPacket), and when. */
	@Nullable
	private static com.yourname.radaraddon.limb.LimbStationViewPacket view;
	private static long viewAt;

	public static void acceptView(com.yourname.radaraddon.limb.LimbStationViewPacket m) {
		view = m;
		viewAt = Util.getMillis();
	}

	/** The last view of station {@code pos} while fresh (null: none yet, another station's, or stale). */
	@Nullable
	public static com.yourname.radaraddon.limb.LimbStationViewPacket view(net.minecraft.core.BlockPos pos) {
		com.yourname.radaraddon.limb.LimbStationViewPacket v = view;
		return v != null && v.station == pos.asLong() && Util.getMillis() - viewAt <= LimbStationRules.FRESH_MS ? v : null;
	}

	/** The player wears a control helmet. */
	public static boolean wearing() {
		Minecraft mc = Minecraft.getInstance();
		return mc.player != null && !LimbHelmetItem.worn(mc.player).isEmpty();
	}

	/** The last state while fresh and the helmet is on (null: none). */
	@Nullable
	public static LimbStationStatePacket state() {
		return wearing() && state != null && Util.getMillis() - stateAt <= LimbStationRules.FRESH_MS ? state : null;
	}

	/** The link's status now (no fresh state: the helmet's own view - unbound or no word from the server yet). */
	public static int status() {
		LimbStationStatePacket s = state();
		if (s != null) {
			return s.status;
		}
		Minecraft mc = Minecraft.getInstance();
		return !wearing() ? LimbStationRules.NO_HELMET : LimbHelmetItem.station(LimbHelmetItem.worn(mc.player)) == null ? LimbStationRules.UNBOUND : LimbStationRules.GONE;
	}

	/** Linked: the helmet commands its station's ship now. */
	public static boolean linked() {
		return status() == LimbStationRules.OK;
	}

	/** What the crosshair is on (linked; null otherwise). */
	@Nullable
	public static LimbAimHit aim() {
		return linked() ? aim : null;
	}

	/** What the station's tentacles hold (LimbTentacleWheel HOLD_*: the most of them). */
	public static int hold() {
		LimbStationStatePacket s = state();
		int h = LimbTentacleWheel.HOLD_NONE;
		for (int i = 0; s != null && i < s.holds.length; i++) {
			h = Math.max(h, s.holds[i]);
		}
		return h;
	}

	/** The station's position (linked; null otherwise). */
	@Nullable
	public static BlockPos station() {
		LimbStationStatePacket s = state();
		return s == null || s.status != LimbStationRules.OK ? null : BlockPos.of(s.station);
	}

	@SubscribeEvent
	public static void onClientTick(TickEvent.ClientTickEvent e) {
		if (e.phase != TickEvent.Phase.END) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		BlockPos st = station();
		if (mc.player == null || mc.level == null || st == null) {
			aim = null;
			return;
		}
		aim = LimbTentacleClient.aim(mc, mc.player, VsPhysics.shipId(VsPhysics.shipAt(mc.level, st)));
	}
}
