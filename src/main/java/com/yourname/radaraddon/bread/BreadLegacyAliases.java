package com.yourname.radaraddon.bread;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.bread.init.BreadLegacyBlockEntityIds;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.ForgeRegistry;
import net.minecraftforge.registries.RegisterEvent;
import net.minecraftforge.registries.RegistryManager;

/**
 * BREAD-B1 §3.4: block-entity ids of the original mod ({@code mianbaos_modernwarfare:<p>}) resolve to ours.
 * <p>
 * Block-entity types are not part of the world's registry snapshot, so {@code MissingMappingsEvent} never fires for
 * them ({@link MianbaoMissingMappings} cannot help); {@code BlockEntity.loadStatic} looks the id up by name. The
 * alias is added while the registry is still open ({@link RegisterEvent}, lowest priority so our types exist): it
 * is then part of the frozen copy, so it survives {@code revertToFrozen} when a world is left and another loaded.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class BreadLegacyAliases {
	public static final String OLD = "mianbaos_modernwarfare";

	private BreadLegacyAliases() {}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onRegister(RegisterEvent event) {
		if (!event.getRegistryKey().equals(ForgeRegistries.Keys.BLOCK_ENTITY_TYPES)) {
			return;
		}
		ForgeRegistry<BlockEntityType<?>> registry = RegistryManager.ACTIVE.getRegistry(ForgeRegistries.Keys.BLOCK_ENTITY_TYPES);
		int added = 0;
		for (String path : BreadLegacyBlockEntityIds.PATHS) {
			ResourceLocation to = new ResourceLocation(RadarAddonMod.MOD_ID, path);
			if (!registry.containsKey(to)) {
				MianbaosModernwarfareMod.LOGGER.warn("bread legacy alias: radaraddon:{} is not registered, skipped", path);
				continue;
			}
			registry.addAlias(new ResourceLocation(OLD, path), to);
			added++;
		}
		MianbaosModernwarfareMod.LOGGER.info("bread legacy aliases: {} block entity types", added);
	}
}
