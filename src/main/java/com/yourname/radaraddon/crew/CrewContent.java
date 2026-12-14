package com.yourname.radaraddon.crew;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.registries.RegisterEvent;

/**
 * CREW-P1 registration (card 3.4): all IDs new and additive - blocks/items {@code crew_seat_driver / _gunner / _commander},
 * item {@code crew_roster}, block entity {@code crew_seat}, entities {@code crew_seat} and {@code crew_member}. Self-contained like
 * ConsoleSeatContent (does not touch RadarAddonMod's DeferredRegisters). Top-level.
 */
@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.MOD)
public final class CrewContent {
    public static CrewSeatBlock SEAT_DRIVER, SEAT_GUNNER, SEAT_COMMANDER;
    public static BlockEntityType<CrewSeatBlockEntity> SEAT_BE;
    public static EntityType<CrewSeatEntity> SEAT_ENTITY;
    public static EntityType<com.yourname.radaraddon.campaign.DeckSeat> DECK;
    public static EntityType<CrewMember> CREW_MEMBER;
    public static CrewRosterItem ROSTER;
    /** CREW-L1 (PL-027): the carousel autoloader (block / item / block entity {@code crew_autoloader}, additions only). */
    public static com.yourname.radaraddon.crew.backend.CrewAutoloaderBlock AUTOLOADER;
    /** User 11-18 "再做一个 4x4 的": the 4 x 4 x 1 carousel ({@code crew_autoloader_large}, additions only; same block entity type). */
    public static com.yourname.radaraddon.crew.backend.CrewAutoloaderLargeBlock AUTOLOADER_LARGE;
    public static BlockEntityType<com.yourname.radaraddon.crew.backend.CrewAutoloaderBlockEntity> AUTOLOADER_BE;

    private CrewContent() {}

    public static ResourceLocation id(String s) {
        return new ResourceLocation("radaraddon", s);
    }

    /** Ship lifecycle listeners (card 3.3b; r4 review 5): VS deleting a ship, TAOV pooling a hull. */
    @SubscribeEvent
    public static void setup(FMLCommonSetupEvent e) {
        com.yourname.radaraddon.vs2.VsPhysics.onShipDeleting(CrewSeats::shipDeleting);
        com.yourname.radaraddon.vs2.VsPhysics.onShipPooled(CrewSeats::shipPooled);
        // CREW-P1b (R8 / N3): runs on a deleted / pooled ship end at the next tick END
        com.yourname.radaraddon.vs2.VsPhysics.onShipDeleting(s -> CrewRoutes.shipGone(com.yourname.radaraddon.vs2.VsPhysics.shipId(s)));
        com.yourname.radaraddon.vs2.VsPhysics.onShipPooled(CrewRoutes::shipGone);
        com.yourname.radaraddon.vs2.VsPhysics.onShipDeleting(s -> CrewFlightOrigins.retire(com.yourname.radaraddon.vs2.VsPhysics.shipId(s)));
        com.yourname.radaraddon.vs2.VsPhysics.onShipPooled(CrewFlightOrigins::retire);
        e.enqueueWork(CrewTaovInstall::tryInstall);
        e.enqueueWork(CrewNetwork::register);                       // CREW-UI1: radaraddon:crew channel
    }

    @SubscribeEvent
    public static void attributes(EntityAttributeCreationEvent e) {
        if (CREW_MEMBER != null) e.put(CREW_MEMBER, CrewMember.attributes().build());
    }

    @SubscribeEvent
    public static void register(RegisterEvent e) {
        e.register(Registries.BLOCK, h -> {
            SEAT_DRIVER = new CrewSeatBlock(CrewSeatAssign.ROLE_DRIVER);
            SEAT_GUNNER = new CrewSeatBlock(CrewSeatAssign.ROLE_GUNNER);
            SEAT_COMMANDER = new CrewSeatBlock(CrewSeatAssign.ROLE_COMMANDER);
            h.register(id("crew_seat_driver"), SEAT_DRIVER);
            h.register(id("crew_seat_gunner"), SEAT_GUNNER);
            h.register(id("crew_seat_commander"), SEAT_COMMANDER);
            AUTOLOADER = new com.yourname.radaraddon.crew.backend.CrewAutoloaderBlock();
            h.register(id("crew_autoloader"), AUTOLOADER);
            AUTOLOADER_LARGE = new com.yourname.radaraddon.crew.backend.CrewAutoloaderLargeBlock();
            h.register(id("crew_autoloader_large"), AUTOLOADER_LARGE);
        });
        e.register(Registries.ITEM, h -> {
            h.register(id("crew_seat_driver"), new BlockItem(SEAT_DRIVER, new Item.Properties()));
            h.register(id("crew_seat_gunner"), new BlockItem(SEAT_GUNNER, new Item.Properties()));
            h.register(id("crew_seat_commander"), new BlockItem(SEAT_COMMANDER, new Item.Properties()));
            ROSTER = new CrewRosterItem(new Item.Properties().stacksTo(1));
            h.register(id("crew_roster"), ROSTER);
            h.register(id("crew_autoloader"), new com.yourname.radaraddon.crew.backend.CrewAutoloaderItem(AUTOLOADER, new Item.Properties()));
            h.register(id("crew_autoloader_large"), new com.yourname.radaraddon.crew.backend.CrewAutoloaderItem(AUTOLOADER_LARGE, new Item.Properties()));
        });
        e.register(Registries.BLOCK_ENTITY_TYPE, h -> {
            // PA-1 (card 3.1, the one allowed change to crew/*): the troop seat shares this block entity type (same id)
            SEAT_BE = BlockEntityType.Builder.of(CrewSeatBlockEntity::new, SEAT_DRIVER, SEAT_GUNNER, SEAT_COMMANDER,
                    com.yourname.radaraddon.para.ParaContent.TROOP_SEAT).build(null);
            h.register(id("crew_seat"), SEAT_BE);
            AUTOLOADER_BE = BlockEntityType.Builder.of(com.yourname.radaraddon.crew.backend.CrewAutoloaderBlockEntity::new, AUTOLOADER, AUTOLOADER_LARGE).build(null);
            h.register(id("crew_autoloader"), AUTOLOADER_BE);
        });
        e.register(Registries.ENTITY_TYPE, h -> {
            SEAT_ENTITY = EntityType.Builder.<CrewSeatEntity>of(CrewSeatEntity::new, MobCategory.MISC)
                    .sized(0.1F, 0.1F).noSummon().fireImmune().clientTrackingRange(10).updateInterval(20)
                    .build("radaraddon:crew_seat");
            h.register(id("crew_seat"), SEAT_ENTITY);
            DECK = EntityType.Builder.<com.yourname.radaraddon.campaign.DeckSeat>of(com.yourname.radaraddon.campaign.DeckSeat::new, MobCategory.MISC)
                    .sized(.1f,.1f).noSummon().fireImmune().clientTrackingRange(10).updateInterval(1)
                    .build("radaraddon:deck_seat");
            h.register(id("deck_seat"), DECK);
            CREW_MEMBER = EntityType.Builder.<CrewMember>of(CrewMember::new, MobCategory.MISC)
                    .sized(0.6F, 1.95F).clientTrackingRange(10).updateInterval(1)   // P1c: carried climbs / hatches sent every tick (smooth)
                    .build("radaraddon:crew_member");
            h.register(id("crew_member"), CREW_MEMBER);
        });
    }
}
