package com.yourname.radaraddon.vehicle.wheel;

import com.yourname.radaraddon.network.TrackNetwork;
import com.yourname.radaraddon.network.WheelVisualEntry;
import com.yourname.radaraddon.network.WheelVisualsCodec;
import com.yourname.radaraddon.network.WheelVisualsPacket;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

/**
 * WP-1 P3 每船批量视觉同步（服务端主线程）：车轮 / 履带 / 起落架格的高频视觉同步（{@code WheelBlockEntityBase#syncVisuals}、履带排尾格变速箱、
 * 液气）不再各自 {@code sendData}（Create 整份 NBT + 每 section 一个方块更新），而是登记进本 tick 的批；{@link TickEvent.ServerTickEvent} END
 * 按（维度，区块）分组，每组一个 {@link WheelVisualsPacket}（{@link PacketDistributor#TRACKING_CHUNK}，船区块同样由 VS 补观察者）。
 * <p>
 * 登记的是方块实体本身，条目在 flush 时才取值（与原来 {@code sendData} 在广播时才序列化同口径；同一格一 tick 登记几次只发一条）。
 * 区块取 {@code getChunkNow}，取不到就丢这一条（40 tick 心跳会补）。顶层类（服务端 tick 事件）；静态批在停服时清空。
 */
@Mod.EventBusSubscriber(modid = "radaraddon")
public final class WheelVisualBatch {
	/** 本 tick 待发的格：维度 → 坐标 → 方块实体（插入序）与维度 → 服务端世界。主线程读写，tick 末清空（无嵌套数据类：事件类的状态都是 JDK 类型）。 */
	private static final Map<ResourceKey<Level>, Map<Long, WheelBlockEntityBase>> CELLS = new HashMap<>();
	private static final Map<ResourceKey<Level>, ServerLevel> LEVELS = new HashMap<>();

	private WheelVisualBatch() {}

	/** 登记本 tick 要同步视觉的格；不在服务端世界（调用方应当不会发生）返回 false，调用方改走 {@code sendData}。 */
	public static boolean add(WheelBlockEntityBase be) {
		if (!(be.getLevel() instanceof ServerLevel level)) return false;
		LEVELS.put(level.dimension(), level);
		CELLS.computeIfAbsent(level.dimension(), k -> new LinkedHashMap<>()).put(be.getBlockPos().asLong(), be);
		return true;
	}

	@SubscribeEvent
	public static void onServerTick(TickEvent.ServerTickEvent event) {
		if (event.phase != TickEvent.Phase.END || CELLS.isEmpty()) return;
		for (Map.Entry<ResourceKey<Level>, Map<Long, WheelBlockEntityBase>> d : CELLS.entrySet()) flush(LEVELS.get(d.getKey()), d.getValue());
		clear();
	}

	@SubscribeEvent
	public static void onServerStopped(ServerStoppedEvent event) {
		clear();
	}

	private static void clear() {
		CELLS.clear();
		LEVELS.clear();
	}

	private static void flush(ServerLevel level, Map<Long, WheelBlockEntityBase> cells) {
		Map<Long, List<WheelVisualEntry>> byChunk = new LinkedHashMap<>();
		for (WheelBlockEntityBase be : cells.values()) {
			if (be.isRemoved() || be.getLevel() != level) continue;
			WheelVisualEntry e = be.snapshotVisuals();
			BlockPos pos = be.getBlockPos();
			byChunk.computeIfAbsent(ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4), k -> new ArrayList<>()).add(e);
		}
		for (Map.Entry<Long, List<WheelVisualEntry>> g : byChunk.entrySet()) {
			long key = g.getKey();
			LevelChunk chunk = level.getChunkSource().getChunkNow(ChunkPos.getX(key), ChunkPos.getZ(key));
			if (chunk == null) continue;
			List<WheelVisualEntry> all = g.getValue();
			for (int from = 0; from < all.size(); from += WheelVisualsCodec.MAX_ENTRIES) {
				List<WheelVisualEntry> part = new ArrayList<>(all.subList(from, Math.min(all.size(), from + WheelVisualsCodec.MAX_ENTRIES)));
				TrackNetwork.CHANNEL.send(PacketDistributor.TRACKING_CHUNK.with(() -> chunk), new WheelVisualsPacket(part));
			}
		}
	}
}
