package com.yourname.radaraddon.wingman;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.FarCoordEntityGuard;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Comparator;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 僚机只在「已经加载」的中心格挂半径 0 票，防止实体被卸掉。
 * 禁止为光电/前视去生成新区块：那会在玩家视距边缘卡死画面。
 * 未加载格靠 {@link #maybeForceTick} 继续飞，不拉地形。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class WingmanChunkTickets {

	private static final TicketType<ChunkPos> TICKET = TicketType.create(
			"radaraddon_wingman",
			Comparator.comparingLong(ChunkPos::toLong),
			200
	);
	private static final int RADIUS_HOLD = 0;
	private static final int MISSING_GRACE = 400;
	private static final int REFRESH_INTERVAL = 80;
	private static final Map<UUID, WingmanChunkTrack> TRACKS = new ConcurrentHashMap<>();

	private WingmanChunkTickets() {}

	@SubscribeEvent
	public static void onJoin(EntityJoinLevelEvent event) {
		if (event.getLevel().isClientSide) return;
		if (!(event.getEntity() instanceof LoyalWingmanEntity wm)) return;
		if (!(event.getLevel() instanceof ServerLevel sl)) return;
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return;
		pulse(sl, wm);
		BlockPos station = wm.stationBlock();
		if (station != null && !station.equals(BlockPos.ZERO)) {
			DroneStationIndex.rememberFromBe(station, wm.getUUID());
		}
	}

	@SubscribeEvent
	public static void onLeave(EntityLeaveLevelEvent event) {
		if (event.getLevel().isClientSide) return;
		Entity e = event.getEntity();
		if (!(e instanceof LoyalWingmanEntity)) return;
		UUID id = e.getUUID();
		if (!(event.getLevel() instanceof ServerLevel sl)) {
			TRACKS.remove(id);
			return;
		}
		drop(sl, id);
	}

	@SubscribeEvent
	public static void onLevelTick(TickEvent.LevelTickEvent event) {
		if (event.phase != TickEvent.Phase.END) return;
		if (!(event.level instanceof ServerLevel sl)) return;
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return;
		int dimKey = System.identityHashCode(sl.dimension());
		Iterator<Map.Entry<UUID, WingmanChunkTrack>> it = TRACKS.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<UUID, WingmanChunkTrack> en = it.next();
			WingmanChunkTrack t = en.getValue();
			if (t.dimKey != dimKey) continue;
			Entity found = sl.getEntity(en.getKey());
			if (found instanceof LoyalWingmanEntity wm && wm.isAlive()) {
				t.missing = 0;
				pulse(sl, wm);
				maybeForceTick(sl, wm);
				continue;
			}
			t.missing++;
			if (t.missing >= MISSING_GRACE) {
				dropTickets(sl, t);
				it.remove();
			}
		}
	}

	public static void pulse(ServerLevel sl, LoyalWingmanEntity wm) {
		if (sl == null || wm == null || wm.isRemoved()) return;
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return;
		WingmanChunkTrack t = TRACKS.computeIfAbsent(wm.getUUID(), k -> new WingmanChunkTrack());
		t.dimKey = System.identityHashCode(sl.dimension());
		t.missing = 0;
		holdLoadedOnly(sl, t, wm.getX(), wm.getY(), wm.getZ(), wm.course);
	}

	public static void forget(ServerLevel sl, UUID id) {
		drop(sl, id);
	}

	private static void maybeForceTick(ServerLevel sl, LoyalWingmanEntity wm) {
		if (wm == null || wm.isRemoved() || sl == null) return;
		if (wm.lastLogicGameTime == sl.getGameTime()) return;
		if (FarCoordEntityGuard.interceptTick(sl, wm)) return;
		wm.tick();
	}

	private static void holdLoadedOnly(ServerLevel sl, WingmanChunkTrack t, double x, double y, double z, float yaw) {
		if (sl == null || t == null) return;
		if (!Double.isFinite(x) || !Double.isFinite(z)) return;
		if (Math.abs(x) > 8.0e6 || Math.abs(z) > 8.0e6) return;
		t.x = x;
		t.y = y;
		t.z = z;
		t.yaw = yaw;
		int cx = Mth.floor(x) >> 4;
		int cz = Mth.floor(z) >> 4;
		if (t.ahead != null) {
			removeTicket(sl, t.ahead, t.aheadRadius);
			t.ahead = null;
			t.aheadRadius = 0;
		}
		if (sl.getChunkSource().getChunkNow(cx, cz) == null) {
			if (t.here != null) {
				removeTicket(sl, t.here, t.hereRadius);
				t.here = null;
				t.hereRadius = 0;
			}
			return;
		}
		ChunkPos here = new ChunkPos(cx, cz);
		long now = sl.getGameTime();
		boolean refresh = now - t.lastHoldTime >= REFRESH_INTERVAL;
		boolean same = t.here != null && t.here.x == here.x && t.here.z == here.z && t.hereRadius == RADIUS_HOLD;
		if (!same) {
			if (t.here != null) removeTicket(sl, t.here, t.hereRadius);
			addTicket(sl, here, RADIUS_HOLD);
			t.here = here;
			t.hereRadius = RADIUS_HOLD;
		} else if (refresh) {
			addTicket(sl, here, RADIUS_HOLD);
		}
		if (refresh) t.lastHoldTime = now;
	}

	private static void addTicket(ServerLevel sl, ChunkPos pos, int radius) {
		if (pos == null) return;
		if (VS2ReflectionHelper.chunkRegionTouchesShipyard(sl, pos.x, pos.z, radius)) return;
		sl.getChunkSource().addRegionTicket(TICKET, pos, radius, pos, false);
	}

	private static void removeTicket(ServerLevel sl, ChunkPos pos, int radius) {
		if (pos == null) return;
		if (VS2ReflectionHelper.chunkRegionTouchesShipyard(sl, pos.x, pos.z, radius)) {
			VS2ReflectionHelper.keepShipyardRegion(sl, pos.x, pos.z, radius);
			return;
		}
		sl.getChunkSource().removeRegionTicket(TICKET, pos, radius, pos, false);
	}

	private static void drop(ServerLevel sl, UUID id) {
		if (id == null) return;
		WingmanChunkTrack t = TRACKS.remove(id);
		dropTickets(sl, t);
	}

	private static void dropTickets(Level level, WingmanChunkTrack t) {
		if (!(level instanceof ServerLevel sl) || t == null) return;
		if (t.here != null) removeTicket(sl, t.here, t.hereRadius);
		if (t.ahead != null && (t.here == null || t.ahead.x != t.here.x || t.ahead.z != t.here.z)) {
			removeTicket(sl, t.ahead, t.aheadRadius);
		}
		t.here = null;
		t.ahead = null;
		t.hereRadius = 0;
		t.aheadRadius = 0;
	}
}
