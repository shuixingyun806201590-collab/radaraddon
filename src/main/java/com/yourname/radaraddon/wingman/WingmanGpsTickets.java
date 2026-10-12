package com.yourname.radaraddon.wingman;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Comparator;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * GPS / 盘旋 / 待命点：和玩家同一套 {@code addRegionTicket}，中心 9×9 能 entity-tick。
 * 挂在锚点上，不是光电镜头。禁止给视距外圈提前生成地形去修光电卡死。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class WingmanGpsTickets {

	private static final TicketType<ChunkPos> TICKET = TicketType.create(
			"radaraddon_wingman_gps",
			Comparator.comparingLong(ChunkPos::toLong),
			80
	);
	/** 半径 4 → 中心 level 29，切比雪夫 2 格仍是 31（entity-tick），够 28 格盘旋圆。 */
	private static final int RADIUS = 4;
	private static final Map<Long, WingmanGpsTrack> TRACKS = new ConcurrentHashMap<>();

	private WingmanGpsTickets() {}

	@SubscribeEvent
	public static void onUnload(LevelEvent.Unload event) {
		if (!(event.getLevel() instanceof ServerLevel sl)) return;
		int dimKey = System.identityHashCode(sl.dimension());
		Iterator<Map.Entry<Long, WingmanGpsTrack>> it = TRACKS.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<Long, WingmanGpsTrack> en = it.next();
			WingmanGpsTrack t = en.getValue();
			if (t == null || t.dimKey != dimKey) continue;
			dropTickets(sl, t);
			it.remove();
		}
	}

	public static void pulse(ServerLevel sl, DroneStationBlockEntity be) {
		if (sl == null || be == null) return;
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return;
		BlockPos station = be.getBlockPos();
		long key = station.asLong();
		ChunkPos[] next = new ChunkPos[WingmanGpsTrack.MAX];
		int n = 0;
		if (be.hasGps()) {
			n = addPoint(sl, next, n, be.gpsAim());
		}
		for (UUID id : be.boundAll()) {
			if (id == null) continue;
			Vec3 last = be.lastWorldOf(id);
			if (last != null) n = addPoint(sl, next, n, last);
			var e = sl.getEntity(id);
			if (e instanceof LoyalWingmanEntity wm && wm.isAlive()) {
				WingmanMode m = wm.getMode();
				if (m == WingmanMode.GPS || m == WingmanMode.ORBIT || m == WingmanMode.HOLD) {
					n = addPoint(sl, next, n, wm.position());
				}
			}
		}
		if (n == 0) {
			forget(sl, station);
			return;
		}
		WingmanGpsTrack t = TRACKS.computeIfAbsent(key, k -> new WingmanGpsTrack());
		t.dimKey = System.identityHashCode(sl.dimension());
		replace(sl, t, next, n);
		t.lastPulse = sl.getGameTime();
	}

	public static void forget(ServerLevel sl, BlockPos station) {
		if (station == null) return;
		WingmanGpsTrack t = TRACKS.remove(station.asLong());
		if (t != null) dropTickets(sl, t);
	}

	private static int addPoint(ServerLevel sl, ChunkPos[] into, int n, Vec3 raw) {
		if (raw == null || n >= WingmanGpsTrack.MAX) return n;
		Vec3 world = WingmanLoadEdge.worldOf(sl, raw.x, raw.y, raw.z);
		if (world == null) return n;
		if (Math.abs(world.x) > 8.0e6 || Math.abs(world.z) > 8.0e6) return n;
		int cx = Mth.floor(world.x) >> 4;
		int cz = Mth.floor(world.z) >> 4;
		if (VS2ReflectionHelper.chunkRegionTouchesShipyard(sl, cx, cz, RADIUS)) return n;
		ChunkPos p = new ChunkPos(cx, cz);
		for (int i = 0; i < n; i++) {
			if (into[i].x == p.x && into[i].z == p.z) return n;
		}
		into[n] = p;
		return n + 1;
	}

	private static void replace(ServerLevel sl, WingmanGpsTrack t, ChunkPos[] next, int n) {
		for (int i = 0; i < t.n; i++) {
			ChunkPos old = t.pos[i];
			if (old == null) continue;
			boolean keep = false;
			for (int j = 0; j < n; j++) {
				if (next[j] != null && next[j].x == old.x && next[j].z == old.z) {
					keep = true;
					break;
				}
			}
			if (!keep) removeTicket(sl, old);
		}
		for (int j = 0; j < n; j++) {
			addTicket(sl, next[j]);
			t.pos[j] = next[j];
		}
		for (int i = n; i < t.n; i++) t.pos[i] = null;
		t.n = n;
	}

	private static void addTicket(ServerLevel sl, ChunkPos pos) {
		if (sl == null || pos == null) return;
		if (VS2ReflectionHelper.chunkRegionTouchesShipyard(sl, pos.x, pos.z, RADIUS)) return;
		sl.getChunkSource().addRegionTicket(TICKET, pos, RADIUS, pos, true);
	}

	private static void removeTicket(ServerLevel sl, ChunkPos pos) {
		if (sl == null || pos == null) return;
		if (VS2ReflectionHelper.chunkRegionTouchesShipyard(sl, pos.x, pos.z, RADIUS)) {
			VS2ReflectionHelper.keepShipyardRegion(sl, pos.x, pos.z, RADIUS);
			return;
		}
		sl.getChunkSource().removeRegionTicket(TICKET, pos, RADIUS, pos, true);
	}

	private static void dropTickets(ServerLevel sl, WingmanGpsTrack t) {
		if (sl == null || t == null) return;
		for (int i = 0; i < t.n; i++) {
			removeTicket(sl, t.pos[i]);
			t.pos[i] = null;
		}
		t.n = 0;
	}
}
