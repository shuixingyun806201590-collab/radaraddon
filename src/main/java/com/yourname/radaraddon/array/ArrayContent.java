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
    public static final ArrayBlock PANEL=new ArrayBlock("naval_panel",false);
    public static final ArrayBlock EDGE=new ArrayBlock("naval_edge",false);
    public static final ArrayBlock CORNER=new ArrayBlock("naval_corner",false);
    public static final ArrayBlock CORE=new ArrayBlock("naval_core",true);
    public static final ArrayBlock PATRIOT=new ArrayBlock("patriot_radar",true);
    public static final ArrayBlock[] BLOCKS={PANEL,EDGE,CORNER,CORE,PATRIOT};
    public static final ArrayBlockItem[] ITEMS=java.util.Arrays.stream(BLOCKS).map(ArrayBlockItem::new).toArray(ArrayBlockItem[]::new);
    public static final BlockEntityType<ArrayPanelEntity> PANEL_ENTITY=BlockEntityType.Builder.of(ArrayPanelEntity::new,PANEL,EDGE,CORNER).build(null);
    public static final BlockEntityType<ArrayCoreEntity> CORE_ENTITY=BlockEntityType.Builder.of(ArrayCoreEntity::new,CORE,PATRIOT).build(null);
    private ArrayContent(){}
    public static ResourceLocation id(String s){return new ResourceLocation("radaraddon",s);}
    @SubscribeEvent public static void register(RegisterEvent e){
        e.register(Registries.BLOCK,h->{for(ArrayBlock b:BLOCKS)h.register(id(b.model),b);});
        e.register(Registries.ITEM,h->{for(int i=0;i<BLOCKS.length;i++)h.register(id(BLOCKS[i].model),ITEMS[i]);});
        e.register(Registries.BLOCK_ENTITY_TYPE,h->{h.register(id("fixed_array_panel"),PANEL_ENTITY);h.register(id("fixed_array_core"),CORE_ENTITY);});
    }
    @SubscribeEvent public static void setup(FMLCommonSetupEvent e){e.enqueueWork(ArrayNetwork::register);}
    @SubscribeEvent public static void creative(BuildCreativeModeTabContentsEvent e){if(e.getTabKey()==CreativeModeTabs.FUNCTIONAL_BLOCKS)for(var i:ITEMS)e.accept(i);}
}
