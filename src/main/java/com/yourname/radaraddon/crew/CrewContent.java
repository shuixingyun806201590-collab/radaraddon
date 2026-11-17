package com.yourname.radaraddon.crew;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.registries.RegisterEvent;

/**
 * CREW-P1 registration (card 3.4): all IDs new and additive - blocks/items {@code crew_seat_driver / _gunner / _commander},
 * block entity {@code crew_seat}, entity {@code crew_seat}. Self-contained like ConsoleSeatContent (does not touch
 * RadarAddonMod's DeferredRegisters). The crew member entity and roster item come with step 3. Top-level.
 */
@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.MOD)
public final class CrewContent {
    public static CrewSeatBlock SEAT_DRIVER, SEAT_GUNNER, SEAT_COMMANDER;
    public static BlockEntityType<CrewSeatBlockEntity> SEAT_BE;
    public static EntityType<CrewSeatEntity> SEAT_ENTITY;

    private CrewContent() {}

    public static ResourceLocation id(String s) {
        return new ResourceLocation("radaraddon", s);
    }

    /** Ship lifecycle listeners (card 3.3b; r4 review 5): VS deleting a ship, TAOV pooling a hull. */
    @SubscribeEvent
    public static void setup(FMLCommonSetupEvent e) {
        com.yourname.radaraddon.vs2.VsPhysics.onShipDeleting(CrewSeats::shipDeleting);
        com.yourname.radaraddon.vs2.VsPhysics.onShipPooled(CrewSeats::shipPooled);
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
        });
        e.register(Registries.ITEM, h -> {
            h.register(id("crew_seat_driver"), new BlockItem(SEAT_DRIVER, new Item.Properties()));
            h.register(id("crew_seat_gunner"), new BlockItem(SEAT_GUNNER, new Item.Properties()));
            h.register(id("crew_seat_commander"), new BlockItem(SEAT_COMMANDER, new Item.Properties()));
        });
        e.register(Registries.BLOCK_ENTITY_TYPE, h -> {
            SEAT_BE = BlockEntityType.Builder.of(CrewSeatBlockEntity::new, SEAT_DRIVER, SEAT_GUNNER, SEAT_COMMANDER).build(null);
            h.register(id("crew_seat"), SEAT_BE);
        });
        e.register(Registries.ENTITY_TYPE, h -> {
            SEAT_ENTITY = EntityType.Builder.<CrewSeatEntity>of(CrewSeatEntity::new, MobCategory.MISC)
                    .sized(0.1F, 0.1F).noSummon().fireImmune().clientTrackingRange(10).updateInterval(20)
                    .build("radaraddon:crew_seat");
            h.register(id("crew_seat"), SEAT_ENTITY);
        });
    }
}
