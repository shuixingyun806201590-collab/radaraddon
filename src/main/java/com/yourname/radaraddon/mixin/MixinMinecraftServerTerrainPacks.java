package com.yourname.radaraddon.mixin;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.level.DataPackConfig;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.lang.reflect.InvocationTargetException;

/**
 * Resolve the terrain default before packs/registries are loaded, on both dedicated and integrated servers. The build's
 * Mixin AP does not remap, so both 1.20.1 official and SRG names are explicit. A missing hook is a startup error, not a world
 * silently generated with a different terrain algorithm. The woven method has no hard reference to a radaraddon class.
 */
@Mixin(MinecraftServer.class)
public abstract class MixinMinecraftServerTerrainPacks {
	@ModifyVariable(
			method = {
					"configurePackRepository(Lnet/minecraft/server/packs/repository/PackRepository;Lnet/minecraft/world/level/DataPackConfig;ZLnet/minecraft/world/flag/FeatureFlagSet;)Lnet/minecraft/world/level/WorldDataConfiguration;",
					"m_246048_(Lnet/minecraft/server/packs/repository/PackRepository;Lnet/minecraft/world/level/DataPackConfig;ZLnet/minecraft/world/flag/FeatureFlagSet;)Lnet/minecraft/world/level/WorldDataConfiguration;"
			},
			at = @At("HEAD"), argsOnly = true, ordinal = 0, remap = false, require = 1
	)
	private static DataPackConfig radaraddon$terrainDefaultSelection(DataPackConfig original, PackRepository repository,
			DataPackConfig config, boolean safeMode, FeatureFlagSet features) {
		try {
			ClassLoader loader = MinecraftServer.class.getClassLoader();
			Class<?> bridge = Class.forName("com.yourname.radaraddon.worldgen.zone.TerrainPackSelection", true, loader);
			return (DataPackConfig) bridge.getMethod("configure", DataPackConfig.class, boolean.class).invoke(null, original, safeMode);
		} catch (InvocationTargetException e) {
			Throwable cause = e.getCause();
			if (cause instanceof RuntimeException failure) throw failure;
			if (cause instanceof Error failure) throw failure;
			throw new IllegalStateException("RadarAddon terrain pack selection failed before world loading", cause);
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException("RadarAddon terrain pack selection bridge is unavailable", e);
		}
	}
}
