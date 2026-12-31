package com.yourname.radaraddon.campaign.soldier;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.RegisterEvent;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import com.yourname.radaraddon.campaign.CampaignCitySiege;

/**
 * PL-016 S8: registers the campaign soldier - one new, additive ID (radaraddon:siege_soldier); no existing ID changes. MISC so
 * no vanilla spawn rule or mob cap ever counts it; 0.6 x 1.95 like an illager (the art stands 2.2 with its helmet; the box is
 * gameplay). Both infantry types share SoldierLod's tracking range. No spawn egg. Top-level.
 */
@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.MOD)
public final class SoldierContent {
    public static final ResourceLocation ID = new ResourceLocation("radaraddon", "siege_soldier");
    public static EntityType<SiegeSoldier> SOLDIER;
    /** SOLDIER-4D2a: the player's soldier - a second additive ID (radaraddon:friendly_soldier), saved with its chunk. */
    public static final ResourceLocation FRIENDLY_ID = new ResourceLocation("radaraddon", "friendly_soldier");
    public static EntityType<FriendlySoldier> FRIENDLY;

    public static final ResourceLocation GRENADE_ID = new ResourceLocation("radaraddon", "soldier_grenade");
    public static EntityType<SoldierGrenadeEntity> GRENADE;
    public static EntityType<SoldierSmokeCloud> CLOUD;
    public static net.minecraft.world.item.Item KIT_PROP, FLASH_PROP, SMOKE_PROP, AT_BUNDLE;
    private SoldierContent() {}

    @SubscribeEvent
    public static void register(RegisterEvent e) {
        e.register(Registries.ITEM, h -> {
            h.register(new ResourceLocation("radaraddon", "gas_mask"), new GasMaskItem());
            AT_BUNDLE = new SoldierThrowableItem();
            h.register(new ResourceLocation("radaraddon","at_bundle_grenade"), AT_BUNDLE);
            KIT_PROP = new SoldierThrowableItem();
            h.register(new ResourceLocation("radaraddon","mechanized_kit_prop"), KIT_PROP);
            FLASH_PROP = new SoldierThrowableItem();
            h.register(new ResourceLocation("radaraddon","infantry_flash"), FLASH_PROP);
            SMOKE_PROP = new SoldierThrowableItem();
            h.register(new ResourceLocation("radaraddon","infantry_smoke_grenade"), SMOKE_PROP);
        });
        e.register(Registries.ENTITY_TYPE, h -> {
            SOLDIER = EntityType.Builder.<SiegeSoldier>of(SiegeSoldier::new, MobCategory.MISC)
                    .sized(0.6f, 1.95f).clientTrackingRange(SoldierLod.TRACKING_CHUNKS).updateInterval(3).build(ID.toString());
            h.register(ID, SOLDIER);
            FRIENDLY = EntityType.Builder.<FriendlySoldier>of(FriendlySoldier::new, MobCategory.MISC)
                    .sized(0.6f, 1.95f).clientTrackingRange(SoldierLod.TRACKING_CHUNKS).updateInterval(3).build(FRIENDLY_ID.toString());
            h.register(FRIENDLY_ID, FRIENDLY);
            GRENADE = EntityType.Builder.<SoldierGrenadeEntity>of(SoldierGrenadeEntity::new, MobCategory.MISC)
                    .sized(0.25f, 0.25f).clientTrackingRange(10).updateInterval(1).build(GRENADE_ID.toString());
            h.register(GRENADE_ID, GRENADE);
            ResourceLocation smoke = new ResourceLocation("radaraddon", "infantry_smoke_cloud");
            CLOUD = EntityType.Builder.<SoldierSmokeCloud>of(SoldierSmokeCloud::new, MobCategory.MISC)
                    .sized(0.1f, 0.1f).noSave().noSummon().clientTrackingRange(12).updateInterval(40).build(smoke.toString());
            h.register(smoke, CLOUD);
        });
    }

    /** Plugs the soldiers into the siege (CampaignCitySiege.infantry, the siege session's seam). */
    @SubscribeEvent
    public static void setup(FMLCommonSetupEvent e) {
        CampaignCitySiege.infantry = new SoldierSource();
        com.yourname.radaraddon.RadarAddonMod.LOGGER.info("[Siege] soldier runtime plugged in (radaraddon:siege_soldier {})", SOLDIER != null ? "registered" : "NOT registered");
    }

    @SubscribeEvent
    public static void attributes(EntityAttributeCreationEvent e) {
        if (SOLDIER != null) e.put(SOLDIER, SiegeSoldier.attributes().build());
        if (FRIENDLY != null) e.put(FRIENDLY, SoldierMob.attributes().build());
    }
}

