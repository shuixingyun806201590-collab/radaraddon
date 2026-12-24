package com.yourname.radaraddon.worldgen.continent;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.worldgen.zone.ZoneTerrainSetup;
import com.yourname.radaraddon.worldgen.zone.TerrainPackPolicy;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraftforge.event.AddPackFindersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.RegisterEvent;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * TERR-2 registration (new names only): density function type {@code radaraddon:continent_field}, features
 * {@code radaraddon:continent_river_water} and {@code radaraddon:continent_fill_gaps}, and the built-in optional data pack
 * {@code radaraddon_continent_terrain} (private v2 settings/density closure; no minecraft worldgen overrides). Its regional
 * router is installed at server start over the original overworld; two features use Forge biome modifiers. Like TERR-1's
 * pack it is a FEATURE source (listed on the create-world screen). The world-loading selection policy enables TERR-2 by
 * default, without a JVM flag, while respecting a saved/manual choice. Both enabled in one world is rejected before terrain
 * generation instead of combining two incompatible overrides.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ContinentTerrainSetup {
	public static final String PACK_ID = TerrainPackPolicy.CONTINENT;
	static final String PACK_DIR = "radaraddon_packs/continent_terrain";

	private ContinentTerrainSetup() {}

	@SubscribeEvent
	public static void onRegister(RegisterEvent event) {
		event.register(Registries.BLOCK, TerracePalette::register);
		event.register(Registries.DENSITY_FUNCTION_TYPE, h ->
				h.register(new ResourceLocation(RadarAddonMod.MOD_ID, "continent_field"), ContinentField.CODEC.codec()));
		event.register(Registries.FEATURE, h -> {
			h.register(new ResourceLocation(RadarAddonMod.MOD_ID, "continent_river_water"), new ContinentRiverWaterFeature());
			h.register(new ResourceLocation(RadarAddonMod.MOD_ID, "continent_fill_gaps"), new ContinentFillGapsFeature());
		});
	}

	@SubscribeEvent
	public static void onAddPackFinders(AddPackFindersEvent event) {
		if (event.getPackType() != PackType.SERVER_DATA || !ZoneTerrainSetup.continentSwitchOn()) return;
		Path root = ModList.get().getModFileById(RadarAddonMod.MOD_ID).getFile().findResource(PACK_DIR.split("/"));
		if (!Files.isDirectory(root)) throw new IllegalStateException("Missing bundled terrain data pack: " + PACK_DIR);
		event.addRepositorySource(consumer -> {
			Pack pack = Pack.readMetaAndCreate(PACK_ID, Component.literal("RadarAddon: campaign continent terrain (TERR-2)"), false,
					id -> new PathPackResources(id, root, true), PackType.SERVER_DATA, Pack.Position.TOP, PackSource.FEATURE);
			if (pack == null) throw new IllegalStateException("Cannot read bundled terrain data pack: " + PACK_ID);
			consumer.accept(pack);
		});
	}
}

