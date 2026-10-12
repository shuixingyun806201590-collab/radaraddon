package com.yourname.radaraddon.activity;

import com.mojang.serialization.Codec;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;

/**
 * 活动维 {@code radaraddon:activity}：超平坦深海，平均水深约 100，可有海沟。
 * 进出与保存/重置走命令，不改网络协议。
 */
public final class ActivityDim {

	public static final ResourceLocation ID = new ResourceLocation(RadarAddonMod.MOD_ID, "activity");
	public static final ResourceKey<Level> KEY = ResourceKey.create(Registries.DIMENSION, ID);

	public static final int MIN_Y = 0;
	public static final int HEIGHT = 384;
	public static final int SEA_Y = 128;
	public static final int AVG_FLOOR_Y = 28;
	public static final int TRENCH_FLOOR_Y = 8;
	public static final int SPAWN_Y = 130;

	public static final double BORDER_CENTER = 0.0;
	public static final double BORDER_SIZE = 8192.0;
	public static final int BLOCK_LIMIT = 4096;

	public static final DeferredRegister<Codec<? extends ChunkGenerator>> CHUNK_GENERATORS =
			DeferredRegister.create(Registries.CHUNK_GENERATOR, RadarAddonMod.MOD_ID);

	public static final RegistryObject<Codec<? extends ChunkGenerator>> ACTIVITY_GENERATOR =
			CHUNK_GENERATORS.register("activity", () -> ActivityChunkGenerator.CODEC);

	private ActivityDim() {}

	public static void register(IEventBus bus) {
		CHUNK_GENERATORS.register(bus);
	}

	public static boolean is(LevelAccessor level) {
		if (level instanceof Level l) {
			return KEY.equals(l.dimension());
		}
		if (level instanceof net.minecraft.world.level.ServerLevelAccessor acc) {
			Level inner = acc.getLevel();
			return inner != null && KEY.equals(inner.dimension());
		}
		return false;
	}

	public static boolean inBlockBounds(int x, int z) {
		return x >= -BLOCK_LIMIT && x <= BLOCK_LIMIT && z >= -BLOCK_LIMIT && z <= BLOCK_LIMIT;
	}

	public static boolean inBlockBounds(double x, double z) {
		return inBlockBounds(Mth.floor(x), Mth.floor(z));
	}

	/** 可玩海面；船坞在 |cx|≈1.75e6，必须当圈外空气，否则 VS 物理化会把整柱海水写进船坞。 */
	public static boolean inChunkBounds(int cx, int cz) {
		int min = (-BLOCK_LIMIT) >> 4;
		int max = BLOCK_LIMIT >> 4;
		return cx >= min && cx <= max && cz >= min && cz <= max;
	}

	public static BlockPos spawnPos() {
		return new BlockPos(0, SPAWN_Y, 0);
	}
}
