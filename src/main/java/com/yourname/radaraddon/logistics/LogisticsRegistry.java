package com.yourname.radaraddon.logistics;

import com.yourname.radaraddon.factory.FactoryLink;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.registries.*;

public final class LogisticsRegistry {
    private static final DeferredRegister<Block> BLOCKS=DeferredRegister.create(ForgeRegistries.BLOCKS,"radaraddon");
    private static final DeferredRegister<Item> ITEMS=DeferredRegister.create(ForgeRegistries.ITEMS,"radaraddon");
    private static final DeferredRegister<BlockEntityType<?>> ENTITIES=DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES,"radaraddon");
    static final RegistryObject<Block> BARRACKS=post("barracks_core",0),AIRPORT=post("airport_control",1),FOB=post("fob_core",2);
    static final RegistryObject<Block> PART=BLOCKS.register("fob_core_part",FobPart::new);
    static final RegistryObject<BlockEntityType<SupplyAnchor>> BE=ENTITIES.register("supply_anchor",
        ()->BlockEntityType.Builder.of(SupplyAnchor::new,BARRACKS.get(),AIRPORT.get(),FOB.get()).build(null));
    private static RegistryObject<Block> post(String id,int type){
        RegistryObject<Block> b=BLOCKS.register(id,()->new SupplyBlock(type));
        ITEMS.register(id,()->new BlockItem(b.get(),new Item.Properties().stacksTo(16)));
        return b;
    }
    public static void register(IEventBus bus){
        BLOCKS.register(bus);ITEMS.register(bus);ENTITIES.register(bus);bus.addListener(LogisticsRegistry::setup);
    }
    static void setup(FMLCommonSetupEvent event){
        event.enqueueWork(()->{
            var server=new SupplyServer();
            FactoryLink.install(server);
            SupplyBaseEndpoint.install(server);
        });
    }
    private LogisticsRegistry(){}
}
