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
    public static final PbkRackBlock RACK = new PbkRackBlock();
    public static final Item BOMB = new Item(new Item.Properties().stacksTo(16));
    public static final Item SUBMUNITION = new Item(new Item.Properties().stacksTo(64));
    public static final Item RACK_ITEM = new BlockItem(RACK,new Item.Properties());
    public static final BlockEntityType<PbkRackBlockEntity> RACK_BE = BlockEntityType.Builder.of(PbkRackBlockEntity::new,RACK).build(null);
    public static final EntityType<PbkBombEntity> BOMB_ENTITY = EntityType.Builder.<PbkBombEntity>of(PbkBombEntity::new,MobCategory.MISC)
            .sized(.5f,.5f).clientTrackingRange(12).updateInterval(1).build("radaraddon:pbk500");
    public static final EntityType<PbkBombEntity> SUB_ENTITY = EntityType.Builder.<PbkBombEntity>of(PbkBombEntity::new,MobCategory.MISC)
            .sized(.2f,.3f).clientTrackingRange(10).updateInterval(1).build("radaraddon:spbe_k");
    public static final SimpleParticleType BURST = new SimpleParticleType(false);
    public static final SimpleParticleType SMOKE = new SimpleParticleType(false);
    private PbkContent() {}
    public static ResourceLocation id(String name) { return new ResourceLocation("radaraddon",name); }
    @SubscribeEvent public static void register(RegisterEvent e) {
        e.register(Registries.BLOCK,h->h.register(id("pbk500_rack"),RACK));
        e.register(Registries.ITEM,h->{h.register(id("pbk500"),BOMB);h.register(id("spbe_k"),SUBMUNITION);h.register(id("pbk500_rack"),RACK_ITEM);});
        e.register(Registries.BLOCK_ENTITY_TYPE,h->h.register(id("pbk500_rack"),RACK_BE));
        e.register(Registries.ENTITY_TYPE,h->{h.register(id("pbk500"),BOMB_ENTITY);h.register(id("spbe_k"),SUB_ENTITY);});
        e.register(Registries.PARTICLE_TYPE,h->{h.register(id("pbk_burst"),BURST);h.register(id("pbk_smoke"),SMOKE);});
    }
    @SubscribeEvent public static void creative(BuildCreativeModeTabContentsEvent e) {
        if(e.getTabKey()==CreativeModeTabs.COMBAT){e.accept(BOMB);e.accept(RACK_ITEM);}
    }
}
