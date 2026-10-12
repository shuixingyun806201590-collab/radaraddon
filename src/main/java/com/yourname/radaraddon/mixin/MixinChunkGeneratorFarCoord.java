package com.yourname.radaraddon.mixin;

import com.yourname.radaraddon.vs2.FarCoordEntityGuard;
import net.minecraft.core.RegistryAccess;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 专用服 2026-09-19 09:38：玩家在炸裂坐标（Erik z≈-1.11e8）触发
 * {@code BuriedTreasure} → {@code getBaseHeight} → C2ME Aquifer AIOOBE。
 * 织进原版，可以硬引用 radaraddon。不要内部类。
 */
@Mixin(value = ChunkGenerator.class, priority = 2100)
public abstract class MixinChunkGeneratorFarCoord {

	@Inject(
			method = {
					"createStructures(Lnet/minecraft/core/RegistryAccess;Lnet/minecraft/world/level/chunk/ChunkGeneratorStructureState;Lnet/minecraft/world/level/StructureManager;Lnet/minecraft/world/level/chunk/ChunkAccess;Lnet/minecraft/world/level/levelgen/structure/templatesystem/StructureTemplateManager;)V",
					"m_255037_(Lnet/minecraft/core/RegistryAccess;Lnet/minecraft/world/level/chunk/ChunkGeneratorStructureState;Lnet/minecraft/world/level/StructureManager;Lnet/minecraft/world/level/chunk/ChunkAccess;Lnet/minecraft/world/level/levelgen/structure/templatesystem/StructureTemplateManager;)V"
			},
			at = @At("HEAD"),
			cancellable = true,
			remap = false,
			require = 0
	)
	private void radaraddon$skipLethalStructures(RegistryAccess registries, ChunkGeneratorStructureState state,
			StructureManager structures, ChunkAccess chunk, StructureTemplateManager templates, CallbackInfo ci) {
		if (FarCoordEntityGuard.skipStructureGen(chunk)) {
			ci.cancel();
		}
	}

	@Inject(
			method = {
					"createReferences(Lnet/minecraft/world/level/WorldGenLevel;Lnet/minecraft/world/level/StructureManager;Lnet/minecraft/world/level/chunk/ChunkAccess;)V",
					"m_223076_(Lnet/minecraft/world/level/WorldGenLevel;Lnet/minecraft/world/level/StructureManager;Lnet/minecraft/world/level/chunk/ChunkAccess;)V"
			},
			at = @At("HEAD"),
			cancellable = true,
			remap = false,
			require = 0
	)
	private void radaraddon$skipLethalRefs(WorldGenLevel level, StructureManager structures, ChunkAccess chunk,
			CallbackInfo ci) {
		if (FarCoordEntityGuard.skipStructureGen(chunk)) {
			ci.cancel();
		}
	}
}
