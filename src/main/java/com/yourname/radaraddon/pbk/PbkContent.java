package com.yourname.radaraddon.pbk;

import net.minecraft.core.registries.Registries;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.RegisterEvent;

/** Additive registry entries; existing ammunition IDs and network packet layouts stay stable. */
@Mod.EventBusSubscriber(modid="radaraddon", bus=Mod.EventBusSubscriber.Bus.MOD)
public final class PbkContent {
    public static PbkRackBlock RACK;
    public static PbkRackBlock JSOW_RACK;
    public static Item BOMB;
    public static Item JSOW;
    public static Item SUBMUNITION;
    public static Item RACK_ITEM;
    public static Item JSOW_RACK_ITEM;
    public static BlockEntityType<PbkRackBlockEntity> RACK_BE;
    public static EntityType<PbkBombEntity> BOMB_ENTITY;
    public static EntityType<PbkBombEntity> JSOW_ENTITY;
    public static EntityType<PbkBombEntity> SUB_ENTITY;
    public static SimpleParticleType BURST;
    public static SimpleParticleType SMOKE;
    private PbkContent() {}
    public static ResourceLocation id(String name) { return new ResourceLocation("radaraddon",name); }
    @SubscribeEvent public static void register(RegisterEvent e) {
        e.register(Registries.BLOCK, h -> {
            RACK = new PbkRackBlock();
            h.register(id("pbk500_rack"), RACK);
            JSOW_RACK = new PbkRackBlock();
            h.register(id("agm154a_rack"), JSOW_RACK);
        });
        e.register(Registries.ITEM, h -> {
            BOMB = new Item(new Item.Properties().stacksTo(16));
            SUBMUNITION = new Item(new Item.Properties().stacksTo(64));
            RACK_ITEM = new BlockItem(RACK, new Item.Properties());
            h.register(id("pbk500"), BOMB);
            h.register(id("spbe_k"), SUBMUNITION);
            h.register(id("pbk500_rack"), RACK_ITEM);
            JSOW = new Item(new Item.Properties().stacksTo(16));
            JSOW_RACK_ITEM = new BlockItem(JSOW_RACK, new Item.Properties());
            h.register(id("agm154a"), JSOW);
            h.register(id("agm154a_rack"), JSOW_RACK_ITEM);
        });
        e.register(Registries.BLOCK_ENTITY_TYPE, h -> {
            RACK_BE = BlockEntityType.Builder.of(PbkRackBlockEntity::new, RACK, JSOW_RACK).build(null);
            h.register(id("pbk500_rack"), RACK_BE);
        });
        e.register(Registries.ENTITY_TYPE, h -> {
            BOMB_ENTITY = EntityType.Builder.<PbkBombEntity>of(PbkBombEntity::new, MobCategory.MISC)
                    .sized(.5f, .5f).clientTrackingRange(12).updateInterval(1).build("radaraddon:pbk500");
            SUB_ENTITY = EntityType.Builder.<PbkBombEntity>of(PbkBombEntity::new, MobCategory.MISC)
                    .sized(.2f, .3f).clientTrackingRange(10).updateInterval(1).build("radaraddon:spbe_k");
            JSOW_ENTITY = EntityType.Builder.<PbkBombEntity>of(PbkBombEntity::new, MobCategory.MISC)
                    .sized(.5f, .5f).clientTrackingRange(12).updateInterval(1).build("radaraddon:agm154a");
            h.register(id("agm154a"), JSOW_ENTITY);
            h.register(id("pbk500"), BOMB_ENTITY);
            h.register(id("spbe_k"), SUB_ENTITY);
        });
        e.register(Registries.PARTICLE_TYPE, h -> {
            BURST = new SimpleParticleType(false);
            SMOKE = new SimpleParticleType(false);
            h.register(id("pbk_burst"), BURST);
            h.register(id("pbk_smoke"), SMOKE);
        });
    }
    @SubscribeEvent public static void creative(BuildCreativeModeTabContentsEvent e) {
        if (e.getTabKey() == CreativeModeTabs.COMBAT) {
            e.accept(BOMB);
            e.accept(RACK_ITEM);
            e.accept(JSOW);
            e.accept(JSOW_RACK_ITEM);
        }
    }
}
