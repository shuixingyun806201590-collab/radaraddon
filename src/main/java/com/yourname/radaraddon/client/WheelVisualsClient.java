package com.yourname.radaraddon.client;

import com.yourname.radaraddon.network.WheelVisualEntry;
import com.yourname.radaraddon.vehicle.wheel.WheelBlockEntityBase;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * WP-1 P3 客户端（主线程）：把 {@code WheelVisualsPacket} 的每条交给已加载的车轮 / 履带 / 起落架方块实体。
 * 只查已有的客户端区块与方块实体——不加载区块、不创建方块实体；不在就丢（首包整份 NBT 会让它建起来，之后的批包才接得上）。
 * 赋值在 {@link WheelBlockEntityBase#applyVisualEntry}，与 NBT 路径同一个方法。顶层类。
 */
public final class WheelVisualsClient {
	private WheelVisualsClient() {}

	public static void apply(List<WheelVisualEntry> entries) {
		ClientLevel level = Minecraft.getInstance().level;
		if (level == null) return;
		long chunkKey = Long.MIN_VALUE;
		LevelChunk chunk = null;
		for (WheelVisualEntry e : entries) {
			BlockPos pos = BlockPos.of(e.pos);
			long key = ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4);
			if (key != chunkKey) {
				chunkKey = key;
				chunk = level.getChunkSource().getChunk(pos.getX() >> 4, pos.getZ() >> 4, ChunkStatus.FULL, false);
			}
			if (chunk == null) continue;
			BlockEntity be = chunk.getBlockEntity(pos, LevelChunk.EntityCreationType.CHECK);
			if (be instanceof WheelBlockEntityBase wheel) wheel.applyVisualEntry(e);
		}
	}
}
