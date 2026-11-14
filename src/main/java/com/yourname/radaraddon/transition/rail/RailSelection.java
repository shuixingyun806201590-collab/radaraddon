package com.yourname.radaraddon.transition.rail;

import com.yourname.radaraddon.RadarAddonMod;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

/**
 * CVBG-RAIL-1 §3.4: which ship each player selected for installing (the ship's slide rail, shipyard position) - valid
 * {@link #VALID_TICKS} ticks, in one dimension. Cleared on logout, dimension change and server stop. Keyed by player,
 * never by ship id. Server side; top-level class.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class RailSelection {

	public static final int VALID_TICKS = 600;

	/** One selection. */
	public record Sel(ResourceKey<Level> dim, long shipId, BlockPos shipRail, long until) {}

	private static final Map<UUID, Sel> SELECTED = new HashMap<>();

	private RailSelection() {}

	public static synchronized void select(ServerPlayer p, long shipId, BlockPos shipRail) {
		SELECTED.put(p.getUUID(), new Sel(p.level().dimension(), shipId, shipRail.immutable(), p.level().getGameTime() + VALID_TICKS));
	}

	/** The player's selection if still valid (same dimension, not expired); null otherwise. */
	@Nullable
	public static synchronized Sel get(ServerPlayer p) {
		Sel s = SELECTED.get(p.getUUID());
		if (s == null) {
			return null;
		}
		if (s.dim() != p.level().dimension() || p.level().getGameTime() > s.until()) {
			SELECTED.remove(p.getUUID());
			return null;
		}
		return s;
	}

	public static synchronized void clear(ServerPlayer p) {
		SELECTED.remove(p.getUUID());
	}

	@SubscribeEvent
	public static synchronized void onLogout(PlayerEvent.PlayerLoggedOutEvent e) {
		SELECTED.remove(e.getEntity().getUUID());
	}

	@SubscribeEvent
	public static synchronized void onDimension(PlayerEvent.PlayerChangedDimensionEvent e) {
		SELECTED.remove(e.getEntity().getUUID());
	}

	@SubscribeEvent
	public static synchronized void onStopping(ServerStoppingEvent e) {
		SELECTED.clear();
	}
}
