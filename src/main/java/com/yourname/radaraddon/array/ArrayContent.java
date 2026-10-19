package com.yourname.radaraddon.array;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.registries.RegisterEvent;

@Mod.EventBusSubscriber(modid="radaraddon",bus=Mod.EventBusSubscriber.Bus.MOD)
public final class ArrayContent {
    public static ArrayBlock PANEL;
    public static ArrayBlock EDGE;
    public static ArrayBlock CORNER;
    public static ArrayBlock CORE;
    public static ArrayBlock PATRIOT;
    public static ArrayBlock[] BLOCKS;
    public static ArrayBlockItem[] ITEMS;
    public static BlockEntityType<ArrayPanelEntity> PANEL_ENTITY;
    public static BlockEntityType<ArrayCoreEntity> CORE_ENTITY;
    private ArrayContent(){}
    public static ResourceLocation id(String s){return new ResourceLocation("radaraddon",s);}
    @SubscribeEvent public static void register(RegisterEvent e){
        e.register(Registries.BLOCK,h->{
            PANEL=new ArrayBlock("naval_panel",false);
            EDGE=new ArrayBlock("naval_edge",false);
            CORNER=new ArrayBlock("naval_corner",false);
            CORE=new ArrayBlock("naval_core",true);
            PATRIOT=new ArrayBlock("patriot_radar",true);
            BLOCKS=new ArrayBlock[]{PANEL,EDGE,CORNER,CORE,PATRIOT};
            for(ArrayBlock b:BLOCKS)h.register(id(b.model),b);
        });
        e.register(Registries.ITEM,h->{
            ITEMS=java.util.Arrays.stream(BLOCKS).map(ArrayBlockItem::new).toArray(ArrayBlockItem[]::new);
            for(int i=0;i<BLOCKS.length;i++)h.register(id(BLOCKS[i].model),ITEMS[i]);
        });
        e.register(Registries.BLOCK_ENTITY_TYPE,h->{
            PANEL_ENTITY=BlockEntityType.Builder.of(ArrayPanelEntity::new,PANEL,EDGE,CORNER).build(null);
            CORE_ENTITY=BlockEntityType.Builder.of(ArrayCoreEntity::new,CORE,PATRIOT).build(null);
            h.register(id("fixed_array_panel"),PANEL_ENTITY);
            h.register(id("fixed_array_core"),CORE_ENTITY);
        });
    }
    @SubscribeEvent public static void setup(FMLCommonSetupEvent e){e.enqueueWork(ArrayNetwork::register);}
    @SubscribeEvent public static void creative(BuildCreativeModeTabContentsEvent e){if(e.getTabKey()==CreativeModeTabs.FUNCTIONAL_BLOCKS)for(var i:ITEMS)e.accept(i);}
}
