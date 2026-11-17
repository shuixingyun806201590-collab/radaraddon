package com.yourname.radaraddon.para;

import com.yourname.radaraddon.crew.CrewSeatAssign;
import com.yourname.radaraddon.crew.CrewSeatBlock;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.RegisterEvent;

/**
 * PA-1 registration (card 3.1 / 3.3): new IDs only, added in this class's own callbacks (K13): the carrier, the paratrooper,
 * the troop seat block / item (a {@link CrewSeatBlock} of role OTHER; its block entity is P1's {@code crew_seat} type, whose
 * valid-block list {@code CrewContent} extends with {@link #TROOP_SEAT}). Self-contained like CrewContent. Top-level.
 */
@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ParaContent {
    public static EntityType<ParaCarrierEntity> CARRIER;
    public static EntityType<ParatrooperEntity> PARATROOPER;
    public static CrewSeatBlock TROOP_SEAT;

    private ParaContent() {}

    public static ResourceLocation id(String s) {
        return new ResourceLocation("radaraddon", s);
    }

    @SubscribeEvent
    public static void setup(FMLCommonSetupEvent e) {
        // card 3.1 ParaEvents / K4 / N3: like P1 - deleted / pooled ships end their boarding orders at the next tick END
        VsPhysics.onShipDeleting(s -> ParaBoarding.shipGone(VsPhysics.shipId(s)));
        VsPhysics.onShipPooled(ParaBoarding::shipGone);
    }

    @SubscribeEvent
    public static void attributes(EntityAttributeCreationEvent e) {
        if (PARATROOPER != null) e.put(PARATROOPER, ParatrooperEntity.attributes().build());
    }

    @SubscribeEvent
    public static void register(RegisterEvent e) {
        e.register(Registries.BLOCK, h -> {
            TROOP_SEAT = new CrewSeatBlock(CrewSeatAssign.ROLE_OTHER);
            h.register(id("troop_seat"), TROOP_SEAT);
        });
        e.register(Registries.ITEM, h -> h.register(id("troop_seat"), new BlockItem(TROOP_SEAT, new Item.Properties())));
        e.register(Registries.ENTITY_TYPE, h -> {
            PARATROOPER = EntityType.Builder.<ParatrooperEntity>of(ParatrooperEntity::new, MobCategory.MISC)
                    .sized(0.6F, 1.95F).clientTrackingRange(10).updateInterval(1).build("radaraddon:paratrooper");
            h.register(id("paratrooper"), PARATROOPER);
            CARRIER = EntityType.Builder.<ParaCarrierEntity>of(ParaCarrierEntity::new, MobCategory.MISC)
                    .sized(0.6F, 0.1F).noSummon().fireImmune().clientTrackingRange(10).updateInterval(1)
                    .build("radaraddon:para_carrier");
            h.register(id("para_carrier"), CARRIER);
        });
    }
}
