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
 * TERR-0 registration: the two new names ({@code radaraddon:zone_blend}, {@code radaraddon:in_zone}) and the built-in
 * optional data pack that overrides four overworld density functions. The pack is registered only with the JVM switch
 * {@value #PACK_SWITCH}=true, and even then as a FEATURE source: listed on the create-world data pack screen, never enabled
 * by itself. Without it the overworld is untouched.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ZoneTerrainSetup {
	public static final String PACK_ID = "radaraddon_zone_terrain";
	static final String PACK_DIR = "radaraddon_packs/zone_terrain";
	/** JVM switch that lists the built-in pack on the create-world screen ({@code -Dradaraddon.zoneTerrainPack=true}). */
	public static final String PACK_SWITCH = "radaraddon.zoneTerrainPack";

	private ZoneTerrainSetup() {}

	@SubscribeEvent
	public static void onRegister(RegisterEvent event) {
		event.register(Registries.DENSITY_FUNCTION_TYPE, h ->
				h.register(new ResourceLocation(RadarAddonMod.MOD_ID, "zone_blend"), ZoneBlendFunction.CODEC.codec()));
		event.register(Registries.MATERIAL_CONDITION, h ->
				h.register(new ResourceLocation(RadarAddonMod.MOD_ID, "in_zone"), InZoneCondition.CODEC.codec()));
	}

	@SubscribeEvent
	public static void onAddPackFinders(AddPackFindersEvent event) {
		if (event.getPackType() != PackType.SERVER_DATA) return;
		if (!Boolean.getBoolean(PACK_SWITCH)) return;   // review 8 1: not even listed unless the JVM switch is on
		Path root = ModList.get().getModFileById(RadarAddonMod.MOD_ID).getFile().findResource(PACK_DIR.split("/"));
		if (!Files.isDirectory(root)) return;
		event.addRepositorySource(consumer -> {
			Pack pack = Pack.readMetaAndCreate(PACK_ID, Component.literal("RadarAddon: zone terrain sample (TERR-0)"), false,
					id -> new PathPackResources(id, root, true), PackType.SERVER_DATA, Pack.Position.TOP, PackSource.FEATURE);
			if (pack != null) consumer.accept(pack);
		});
	}
}
