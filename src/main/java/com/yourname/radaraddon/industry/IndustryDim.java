package com.yourname.radaraddon.industry;

import com.mojang.serialization.Codec;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;

/**
 * 公共工业维 {@code radaraddon:industry}：9×9 区块平台，不刷怪、不组 VS 船。
 * 进出走命令/方块，不改网络协议。
 */
public final class IndustryDim {

	public static final ResourceLocation ID = new ResourceLocation(RadarAddonMod.MOD_ID, "industry");
	public static final ResourceKey<Level> KEY = ResourceKey.create(Registries.DIMENSION, ID);

	/** 区块范围 cx,cz ∈ [-4, +4]，共 81 块。 */
	public static final int CHUNK_MIN = -4;
	public static final int CHUNK_MAX = 4;
	public static final int CHUNK_SPAN = CHUNK_MAX - CHUNK_MIN + 1;

	/** 方块 X/Z：-64 .. 79（含）。 */
	public static final int BLOCK_MIN = CHUNK_MIN << 4;
	public static final int BLOCK_MAX = (CHUNK_MAX << 4) + 15;

	public static final int BEDROCK_Y = 63;
	public static final int PLATFORM_Y = 64;
	public static final int SPAWN_Y = 65;

	public static final double BORDER_CENTER = 8.0;
	public static final double BORDER_SIZE = 144.0;
	/** 地面样式：2=白混凝土铺面 + 黑混凝土区块缝。旧档低于此值会重铺地面（不拆玩家机器）。 */
	public static final int PLATFORM_STYLE = 2;

	public static final DeferredRegister<Codec<? extends ChunkGenerator>> CHUNK_GENERATORS =
			DeferredRegister.create(Registries.CHUNK_GENERATOR, RadarAddonMod.MOD_ID);

	public static final RegistryObject<Codec<? extends ChunkGenerator>> INDUSTRY_GENERATOR =
			CHUNK_GENERATORS.register("industry", () -> IndustryChunkGenerator.CODEC);

	private IndustryDim() {}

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

	public static boolean inChunkBounds(int cx, int cz) {
		return cx >= CHUNK_MIN && cx <= CHUNK_MAX && cz >= CHUNK_MIN && cz <= CHUNK_MAX;
	}

	public static boolean inBlockBounds(int x, int z) {
		return x >= BLOCK_MIN && x <= BLOCK_MAX && z >= BLOCK_MIN && z <= BLOCK_MAX;
	}

	public static boolean inBlockBounds(double x, double z) {
		return inBlockBounds(net.minecraft.util.Mth.floor(x), net.minecraft.util.Mth.floor(z));
	}

	public static BlockPos spawnPos() {
		return new BlockPos(8, SPAWN_Y, 8);
	}

	/** 白混凝土铺面，区块缝黑混凝土。 */
	public static BlockState platformBlock(int wx, int wz) {
		int lx = wx & 15;
		int lz = wz & 15;
		if (lx == 0 || lx == 15 || lz == 0 || lz == 15) {
			return Blocks.BLACK_CONCRETE.defaultBlockState();
		}
		return Blocks.WHITE_CONCRETE.defaultBlockState();
	}

	/** 旧花纹地面可被重铺；玩家放上去的机器不碰。 */
	public static boolean isReplaceableFloor(BlockState state) {
		if (state == null || state.isAir()) return true;
		return state.is(Blocks.WHITE_CONCRETE)
				|| state.is(Blocks.BLACK_CONCRETE)
				|| state.is(Blocks.GRAY_CONCRETE)
				|| state.is(Blocks.LIGHT_BLUE_CONCRETE)
				|| state.is(Blocks.ORANGE_GLAZED_TERRACOTTA)
				|| state.is(Blocks.YELLOW_GLAZED_TERRACOTTA);
	}
}
