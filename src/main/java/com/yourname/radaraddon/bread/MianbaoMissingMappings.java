package com.yourname.radaraddon.bread;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.IForgeRegistry;
import net.minecraftforge.registries.MissingMappingsEvent;

/**
 * 旧包 {@code mianbaos_modernwarfare:*} → {@code radaraddon:*}。
 * 同 path 优先；烟雾发射器高度/左右/装填变体折叠到三个本体。
 * 方块实体类型不进存档快照，这里收不到它们的缺失事件；其别名见 {@link BreadLegacyAliases}。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class MianbaoMissingMappings {
	private static final String OLD = "mianbaos_modernwarfare";

	private MianbaoMissingMappings() {}

	@SubscribeEvent
	public static void onMissing(MissingMappingsEvent event) {
		remap(event, ForgeRegistries.Keys.BLOCKS, ForgeRegistries.BLOCKS);
		remap(event, ForgeRegistries.Keys.ITEMS, ForgeRegistries.ITEMS);
		remap(event, ForgeRegistries.Keys.ENTITY_TYPES, ForgeRegistries.ENTITY_TYPES);
		remap(event, ForgeRegistries.Keys.BLOCK_ENTITY_TYPES, ForgeRegistries.BLOCK_ENTITY_TYPES);
		remap(event, ForgeRegistries.Keys.SOUND_EVENTS, ForgeRegistries.SOUND_EVENTS);
		remap(event, ForgeRegistries.Keys.PARTICLE_TYPES, ForgeRegistries.PARTICLE_TYPES);
		// BREAD-B1: potion effects are in the world snapshot too (11 ported, same path)
		remap(event, ForgeRegistries.Keys.MOB_EFFECTS, ForgeRegistries.MOB_EFFECTS);
		// BREAD-HMG: for a day the round was registered as radaraddon:gun_turrettanshe - worlds played then have that id in
		// their snapshot; without this Forge asks about a missing registry entry when such a world is opened
		for (MissingMappingsEvent.Mapping<net.minecraft.world.entity.EntityType<?>> mapping : event.getMappings(ForgeRegistries.Keys.ENTITY_TYPES, RadarAddonMod.MOD_ID)) {
			if ("gun_turrettanshe".equals(mapping.getKey().getPath())) {
				mapping.remap(com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities.BREAD_HMG_BULLET.get());
			}
		}
	}

	private static <T> void remap(MissingMappingsEvent event, ResourceKey<? extends Registry<T>> key,
			IForgeRegistry<T> registry) {
		for (MissingMappingsEvent.Mapping<T> mapping : event.getMappings(key, OLD)) {
			T target = resolve(registry, mapping.getKey().getPath());
			if (target != null) {
				mapping.remap(target);
			}
		}
	}

	private static <T> T resolve(IForgeRegistry<T> registry, String path) {
		ResourceLocation same = new ResourceLocation(RadarAddonMod.MOD_ID, path);
		if (registry.containsKey(same)) {
			return registry.getValue(same);
		}
		String alias = aliasPath(registry, path);
		if (alias == null) {
			return null;
		}
		ResourceLocation id = new ResourceLocation(RadarAddonMod.MOD_ID, alias);
		return registry.containsKey(id) ? registry.getValue(id) : null;
	}

	private static String aliasPath(IForgeRegistry<?> registry, String path) {
		boolean be = registry == ForgeRegistries.BLOCK_ENTITY_TYPES;
		// "radio" is not aliased any more: radaraddon:radio (the decorative radio) has the same path and wins above
		// (BREAD-FULL M1, user 11-18). It used to fall back to company_hall.
		if ("seatblock_2".equals(path)) {
			return "seatblock";
		}
		if ("gun_turrettanshe".equals(path)) {
			return "bread_hmg_bullet";   // BREAD-HMG: the machine-gun round got a name without "tanshe" (BreadHmgBulletRules)
		}
		if (path.contains("smokelaunchersanxing")) {
			return be ? "smoke_launcher" : "smokelaunchersanxing";
		}
		if (path.contains("fuheshase") || (path.contains("multiplesmoke") && path.contains("shase"))) {
			return be ? "smoke_launcher" : "multiplesmokelauncherfuheshase";
		}
		if (path.contains("multiplesmokelauncher") && path.contains("fuhe")) {
			return be ? "smoke_launcher" : "multiplesmokelauncherfuhe";
		}
		return null;
	}
}
