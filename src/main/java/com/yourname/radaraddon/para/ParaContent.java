package com.yourname.radaraddon.para;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.RegisterEvent;

/**
 * PA-1 registration (card 3.1 / 3.3): new IDs only, added in this class's own callbacks (K13). Step 2 registers the carrier;
 * the paratrooper and the troop seat come in step 3. Self-contained like CrewContent. Top-level.
 */
@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ParaContent {
    public static EntityType<ParaCarrierEntity> CARRIER;

    private ParaContent() {}

    public static ResourceLocation id(String s) {
        return new ResourceLocation("radaraddon", s);
    }

    @SubscribeEvent
    public static void register(RegisterEvent e) {
        e.register(Registries.ENTITY_TYPE, h -> {
            CARRIER = EntityType.Builder.<ParaCarrierEntity>of(ParaCarrierEntity::new, MobCategory.MISC)
                    .sized(0.6F, 0.1F).noSummon().fireImmune().clientTrackingRange(10).updateInterval(1)
                    .build("radaraddon:para_carrier");
            h.register(id("para_carrier"), CARRIER);
        });
    }
}
