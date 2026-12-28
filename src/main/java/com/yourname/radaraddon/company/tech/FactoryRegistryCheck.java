package com.yourname.radaraddon.company.tech;

import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.registries.ForgeRegistries;

/** TechCatalog may be initialized before item registration. Check the finished registry on both sides. */
@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.MOD)
public final class FactoryRegistryCheck {
    private FactoryRegistryCheck() {}

    @SubscribeEvent
    public static void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> TechCatalog.bindItems(FactoryRegistryCheck::hasItem));
    }

    private static boolean hasItem(String itemId) {
        ResourceLocation id = ResourceLocation.tryParse(itemId);
        return id != null && !"minecraft:air".equals(id.toString()) && ForgeRegistries.ITEMS.containsKey(id);
    }
}
