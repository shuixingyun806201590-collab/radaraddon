package com.yourname.radaraddon.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.crane.rig.CranePartEntity;
import com.yourname.radaraddon.crane.rig.CraneRigSpike;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * RIG-0 spike owner, client side: spike parts are posed by the same formula as on the server, every client tick after
 * the world ticked (ClientTickEvent END), from the client's game time. If the server's synced pose (entity data) for its
 * tick disagrees by more than 2°, the motion is re-phased to it (TK-005 servo rule). Tables cleared on level unload and
 * logout. Client only. Top-level class.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class CraneRigSpikeClient {

	static final double REPHASE_DEG = 2.0;

	private static final Set<CranePartEntity> PARTS = Collections.newSetFromMap(new WeakHashMap<>());
	/** Per part: its motion as this client runs it, and the synced tick it was last checked against. */
	private static final Map<CranePartEntity, CraneRigSpike.Params> MOTION = new WeakHashMap<>();
	private static final Map<CranePartEntity, Integer> CHECKED = new WeakHashMap<>();

	private CraneRigSpikeClient() {}

	@SubscribeEvent
	public static void onJoin(EntityJoinLevelEvent event) {
		if (event.getLevel().isClientSide() && event.getEntity() instanceof CranePartEntity e) {
			PARTS.add(e);
		}
	}

	@SubscribeEvent
	public static void onClientTick(TickEvent.ClientTickEvent event) {
		if (event.phase != TickEvent.Phase.END || PARTS.isEmpty()) {
			return;
		}
		ClientLevel level = Minecraft.getInstance().level;
		if (level == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level) || Minecraft.getInstance().isPaused()) {
			return;
		}
		long tick = level.getGameTime();
		for (CranePartEntity e : new ArrayList<>(PARTS)) {
			if (!e.isAlive() || e.level() != level) {
				continue;
			}
			CraneRigSpike.Params p = e.spikeParams();
			if (p == null) {
				continue;
			}
			CraneRigSpike.Params run = MOTION.getOrDefault(e, p);
			int synced = e.syncedTick();
			Integer last = CHECKED.get(e);
			if (last == null || last != synced) {
				CHECKED.put(e, synced);
				double[] server = e.syncedRotation();
				if (angle(run.rotationAt(synced), server) > REPHASE_DEG) {
					run = run.rephased(server, synced);
				}
			}
			MOTION.put(e, run);
			e.setPose(run.anchor(), run.rotationAt(tick));
		}
	}

	@SubscribeEvent
	public static void onUnload(LevelEvent.Unload event) {
		if (event.getLevel().isClientSide()) {
			clear();
		}
	}

	@SubscribeEvent
	public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
		clear();
	}

	private static void clear() {
		PARTS.clear();
		MOTION.clear();
		CHECKED.clear();
	}

	private static double angle(double[] a, double[] b) {
		double dot = Math.abs(a[0] * b[0] + a[1] * b[1] + a[2] * b[2] + a[3] * b[3]);
		return Math.toDegrees(2.0 * Math.acos(Math.min(1.0, dot)));
	}
}
