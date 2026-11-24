package com.yourname.radaraddon.worldgen.continent;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.worldgen.zone.ZoneTerrainSetup;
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
 * TERR-2 registration (new names only): density function types {@code radaraddon:continent_field} and
 * {@code radaraddon:continent_clip} (card 3.6), features
 * {@code radaraddon:continent_river_water} and {@code radaraddon:continent_fill_gaps}, and the built-in optional data pack
 * {@code radaraddon_continent_terrain} (overrides six overworld density functions and {@code noise_settings/overworld}, where
 * only temperature, vegetation and final_density are wrapped; adds the two features through Forge biome modifiers). Like TERR-1's
 * pack it is a FEATURE source (listed on the create-world screen, never enabled by itself) and only offered with the JVM switch
 * {@code -Dradaraddon.zoneTerrainPack=true} (TERR-1's pack then is not offered: it needs {@code =terr1}). Both enabled in one
 * world (an old world that had TERR-1's) is refused at server start: ERROR, no guide.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ContinentTerrainSetup {
	public static final String PACK_ID = "radaraddon_continent_terrain";
	static final String PACK_DIR = "radaraddon_packs/continent_terrain";

	private ContinentTerrainSetup() {}

	@SubscribeEvent
	public static void onRegister(RegisterEvent event) {
		event.register(Registries.DENSITY_FUNCTION_TYPE, h ->
				{
					h.register(new ResourceLocation(RadarAddonMod.MOD_ID, "continent_field"), ContinentField.CODEC.codec());
					h.register(new ResourceLocation(RadarAddonMod.MOD_ID, "continent_clip"), ContinentClip.CODEC.codec());
				});
		event.register(Registries.FEATURE, h -> {
			h.register(new ResourceLocation(RadarAddonMod.MOD_ID, "continent_river_water"), new ContinentRiverWaterFeature());
			h.register(new ResourceLocation(RadarAddonMod.MOD_ID, "continent_fill_gaps"), new ContinentFillGapsFeature());
		});
	}

	@SubscribeEvent
	public static void onAddPackFinders(AddPackFindersEvent event) {
		if (event.getPackType() != PackType.SERVER_DATA || !ZoneTerrainSetup.continentSwitchOn()) return;
		Path root = ModList.get().getModFileById(RadarAddonMod.MOD_ID).getFile().findResource(PACK_DIR.split("/"));
		if (!Files.isDirectory(root)) return;
		event.addRepositorySource(consumer -> {
			Pack pack = Pack.readMetaAndCreate(PACK_ID, Component.literal("RadarAddon: campaign continent terrain (TERR-2)"), false,
					id -> new PathPackResources(id, root, true), PackType.SERVER_DATA, Pack.Position.TOP, PackSource.FEATURE);
			if (pack != null) consumer.accept(pack);
		});
	}
}
