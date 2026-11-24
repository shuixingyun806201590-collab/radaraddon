package com.yourname.radaraddon.worldgen.zone;

import com.yourname.radaraddon.RadarAddonMod;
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
 * TERR-0/TERR-1 registration: the names {@code radaraddon:zone_blend} (TERR-0 sample, registered but unused),
 * {@code radaraddon:in_zone} and {@code radaraddon:zone_field} (TERR-1), and the built-in optional data pack that wraps vanilla
 * {@code overworld/continents}, {@code overworld/erosion} and {@code overworld/offset}. The pack is a FEATURE source, so it is listed on the create-world
 * data pack screen but never enabled by itself: without it the overworld settings are untouched. It is only offered at all with
 * the JVM switch {@code -Dradaraddon.zoneTerrainPack=true} (TERR-0 review, must-do 1); the integration session decides when the
 * switch goes.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ZoneTerrainSetup {
	public static final String PACK_ID = "radaraddon_zone_terrain";
	static final String PACK_DIR = "radaraddon_packs/zone_terrain";

	private ZoneTerrainSetup() {}

	@SubscribeEvent
	public static void onRegister(RegisterEvent event) {
		event.register(Registries.DENSITY_FUNCTION_TYPE, h -> {
			h.register(new ResourceLocation(RadarAddonMod.MOD_ID, "zone_blend"), ZoneBlendFunction.CODEC.codec());
			h.register(new ResourceLocation(RadarAddonMod.MOD_ID, "zone_field"), ZoneFieldFunction.CODEC.codec());
		});
		event.register(Registries.MATERIAL_CONDITION, h ->
				h.register(new ResourceLocation(RadarAddonMod.MOD_ID, "in_zone"), InZoneCondition.CODEC.codec()));
	}

	/** JVM switch for offering TERR-1's pack: {@code -Dradaraddon.zoneTerrainPack=terr1} (default off). Since TERR-2 (Fable review
	 *  11-24 must-do 1) one switch value offers one pack: {@code =true} offers only TERR-2's continent pack, so the two packs (both
	 *  override continents/erosion/offset) are never offered together. */
	public static boolean packSwitchOn() {
		return "terr1".equals(System.getProperty(PACK_SWITCH));
	}

	/** {@code -Dradaraddon.zoneTerrainPack=true}: offer TERR-2's continent pack. */
	public static boolean continentSwitchOn() {
		return "true".equals(System.getProperty(PACK_SWITCH));
	}

	public static final String PACK_SWITCH = "radaraddon.zoneTerrainPack";

	@SubscribeEvent
	public static void onAddPackFinders(AddPackFindersEvent event) {
		if (event.getPackType() != PackType.SERVER_DATA || !packSwitchOn()) return;
		Path root = ModList.get().getModFileById(RadarAddonMod.MOD_ID).getFile().findResource(PACK_DIR.split("/"));
		if (!Files.isDirectory(root)) return;
		event.addRepositorySource(consumer -> {
			Pack pack = Pack.readMetaAndCreate(PACK_ID, Component.literal("RadarAddon: campaign zone terrain (TERR-1)"), false,
					id -> new PathPackResources(id, root, true), PackType.SERVER_DATA, Pack.Position.TOP, PackSource.FEATURE);
			if (pack != null) consumer.accept(pack);
		});
	}
}
