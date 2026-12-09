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
 * {@code overworld/continents}, {@code overworld/erosion} and {@code overworld/offset}. Both terrain packs remain discoverable
 * so existing selections can be reopened without launcher flags. FEATURE prevents Minecraft from adding both on its own;
 * {@link TerrainPackSelection} chooses TERR-2 by default while respecting explicit disablement and existing TERR-1 saves.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ZoneTerrainSetup {
	public static final String PACK_ID = TerrainPackPolicy.LEGACY;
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

	/** Compatibility accessor: the legacy pack is always discoverable; selection is decided per world. */
	public static boolean packSwitchOn() {
		return true;
	}

	/** The continent pack is always discoverable, including when a launch switch suppresses its default selection. */
	public static boolean continentSwitchOn() {
		return true;
	}

	public static final String PACK_SWITCH = TerrainPackPolicy.SWITCH;

	@SubscribeEvent
	public static void onAddPackFinders(AddPackFindersEvent event) {
		if (event.getPackType() != PackType.SERVER_DATA || !packSwitchOn()) return;
		Path root = ModList.get().getModFileById(RadarAddonMod.MOD_ID).getFile().findResource(PACK_DIR.split("/"));
		if (!Files.isDirectory(root)) throw new IllegalStateException("Missing bundled terrain data pack: " + PACK_DIR);
		event.addRepositorySource(consumer -> {
			Pack pack = Pack.readMetaAndCreate(PACK_ID, Component.literal("RadarAddon: campaign zone terrain (TERR-1)"), false,
					id -> new PathPackResources(id, root, true), PackType.SERVER_DATA, Pack.Position.TOP, PackSource.FEATURE);
			if (pack == null) throw new IllegalStateException("Cannot read bundled terrain data pack: " + PACK_ID);
			consumer.accept(pack);
		});
	}
}

