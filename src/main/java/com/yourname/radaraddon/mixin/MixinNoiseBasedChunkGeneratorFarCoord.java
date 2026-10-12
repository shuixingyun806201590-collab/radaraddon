package com.yourname.radaraddon.mixin;

import com.yourname.radaraddon.vs2.FarCoordEntityGuard;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

/**
 * 藏宝图 {@code getBaseHeight} 与 NOISE 阶段都会走进 Aquifer。
 * 炸裂 XZ 返回海平面高度 / 原 chunk，不采噪声。不要内部类。
 */
@Mixin(value = NoiseBasedChunkGenerator.class, priority = 2100)
public abstract class MixinNoiseBasedChunkGeneratorFarCoord {

	@Inject(
			method = {
					"getBaseHeight(IILnet/minecraft/world/level/levelgen/Heightmap$Types;Lnet/minecraft/world/level/LevelHeightAccessor;Lnet/minecraft/world/level/levelgen/RandomState;)I",
					"m_214096_(IILnet/minecraft/world/level/levelgen/Heightmap$Types;Lnet/minecraft/world/level/LevelHeightAccessor;Lnet/minecraft/world/level/levelgen/RandomState;)I"
			},
			at = @At("HEAD"),
			cancellable = true,
			remap = false,
			require = 0
	)
	private void radaraddon$skipLethalHeight(int x, int z, Heightmap.Types type, LevelHeightAccessor height,
			RandomState random, CallbackInfoReturnable<Integer> cir) {
		if (!FarCoordEntityGuard.skipHeightSample(x, z)) {
			return;
		}
		int y = 64;
		if (height != null) {
			int min = height.getMinBuildHeight();
			int max = height.getMaxBuildHeight() - 1;
			if (y < min) {
				y = min;
			}
			if (y > max) {
				y = max;
			}
		}
		cir.setReturnValue(y);
	}

	@Inject(
			method = {
					"fillFromNoise(Ljava/util/concurrent/Executor;Lnet/minecraft/world/level/levelgen/blending/Blender;Lnet/minecraft/world/level/levelgen/RandomState;Lnet/minecraft/world/level/StructureManager;Lnet/minecraft/world/level/chunk/ChunkAccess;)Ljava/util/concurrent/CompletableFuture;",
					"m_213974_(Ljava/util/concurrent/Executor;Lnet/minecraft/world/level/levelgen/blending/Blender;Lnet/minecraft/world/level/levelgen/RandomState;Lnet/minecraft/world/level/StructureManager;Lnet/minecraft/world/level/chunk/ChunkAccess;)Ljava/util/concurrent/CompletableFuture;"
			},
			at = @At("HEAD"),
			cancellable = true,
			remap = false,
			require = 0
	)
	private void radaraddon$skipLethalNoise(Executor executor, Blender blender, RandomState random,
			StructureManager structures, ChunkAccess chunk,
			CallbackInfoReturnable<CompletableFuture<ChunkAccess>> cir) {
		if (FarCoordEntityGuard.skipNoiseFill(chunk)) {
			cir.setReturnValue(CompletableFuture.completedFuture(chunk));
		}
	}
}
