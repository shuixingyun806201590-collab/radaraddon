package com.yourname.radaraddon.transition;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.combat.ShipLostReason;
import com.yourname.radaraddon.vs2.VS2ShipOps;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * CVBG-RAIL-1 §3.9-8: an empty ship left by a failed release (when deleting it on the spot failed) or an empty shell
 * left by a failed install write-back. Retried every tick for {@link #MAX_WAIT} ticks, loaded or not (VS deletes an
 * unloaded ship directly; an emptied one never loads - gate-2 review M1); given up with a WARN otherwise. Cleared on server stop (a leftover empty ship is
 * logged, never guessed at). Top-level class.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class PendingShipDeletes {

	public static final int MAX_WAIT = 40;

	private record Entry(ResourceKey<Level> dim, long shipId, long until) {}

	private static final List<Entry> QUEUE = new ArrayList<>();

	private PendingShipDeletes() {}

	public static synchronized void add(ServerLevel level, long shipId) {
		if (level == null || shipId <= 0L) {
			return;
		}
		QUEUE.add(new Entry(level.dimension(), shipId, level.getGameTime() + MAX_WAIT));
	}

	@SubscribeEvent
	public static void onServerTick(TickEvent.ServerTickEvent e) {
		if (e.phase != TickEvent.Phase.END) {
			return;
		}
		List<Entry> now;
		synchronized (PendingShipDeletes.class) {
			if (QUEUE.isEmpty()) {
				return;
			}
			now = new ArrayList<>(QUEUE);
		}
		MinecraftServer server = e.getServer();
		for (Entry en : now) {
			ServerLevel level = server.getLevel(en.dim());
			boolean done = false;
			try {
				Object ship = level == null ? null : VsPhysics.shipById(level, en.shipId());
				// loaded or not: VS deletes an unloaded ship directly; an empty one never loads (gate-2 review M1)
				if (level != null && ship != null) {
					done = VS2ShipOps.deleteShipConfirmed(level, ship, ShipLostReason.DELETED_BY_SHIPYARD);
				} else if (level != null && VS2ShipOps.shipPresence(server, en.shipId()) == com.yourname.radaraddon.vs2.ShipPresence.ABSENT) {
					done = true;                      // already gone (VS removes massless loaded ships itself)
				}
				if (!done && level != null && level.getGameTime() > en.until()) {
					RadarAddonMod.LOGGER.warn("[CVBG] gave up deleting empty ship #{} after {} ticks (left in the world, empty)",
							en.shipId(), MAX_WAIT);
					done = true;
				}
			} catch (RuntimeException ex) {
				RadarAddonMod.LOGGER.error("[CVBG] deleting empty ship #{} failed", en.shipId(), ex);
				done = true;
			}
			if (done) {
				synchronized (PendingShipDeletes.class) {
					QUEUE.remove(en);
				}
			}
		}
	}

	@SubscribeEvent
	public static synchronized void onServerStopping(ServerStoppingEvent e) {
		for (Iterator<Entry> it = QUEUE.iterator(); it.hasNext(); ) {
			Entry en = it.next();
			RadarAddonMod.LOGGER.warn("[CVBG] server stopping: empty ship #{} was not deleted (left in the world, empty)", en.shipId());
			it.remove();
		}
	}
}
