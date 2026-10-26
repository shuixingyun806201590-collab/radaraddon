package com.yourname.radaraddon.linecharge;

import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/** UR-77 line charge (UR77-1): new ids only, no entity type (the rope is a SavedData record). */
public final class LineChargeRegistry {
    public static final DeferredRegister<Block> BLOCKS=DeferredRegister.create(ForgeRegistries.BLOCKS,"radaraddon");
    public static final DeferredRegister<Item> ITEMS=DeferredRegister.create(ForgeRegistries.ITEMS,"radaraddon");
    public static final DeferredRegister<BlockEntityType<?>> BES=DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES,"radaraddon");
    public static final RegistryObject<Block> LAUNCHER=BLOCKS.register("ur77_launcher",LineChargeLauncherBlock::new);
    public static final RegistryObject<Item> LAUNCHER_ITEM=ITEMS.register("ur77_launcher",()->new LineChargeLauncherItem(LAUNCHER.get()));
    public static final RegistryObject<Item> CHARGE=ITEMS.register("ur77_line_charge",LineChargeAmmoItem::new);
    public static final RegistryObject<BlockEntityType<LineChargeLauncherBlockEntity>> LAUNCHER_BE=BES.register("ur77_launcher",
        ()->BlockEntityType.Builder.of(LineChargeLauncherBlockEntity::new,LAUNCHER.get()).build(null));
    private LineChargeRegistry(){}
    public static void register(IEventBus bus){
        LineChargeNetwork.init();
        BLOCKS.register(bus);ITEMS.register(bus);BES.register(bus);
        bus.addListener(LineChargeRegistry::tab);
    }
    /** Listed in the fleet missiles tab next to the other launchers. */
    private static void tab(net.minecraftforge.event.BuildCreativeModeTabContentsEvent e){
        if(e.getTabKey().equals(com.yourname.radaraddon.fleet.FleetRegistry.TAB.getKey())){e.accept(LAUNCHER_ITEM.get());e.accept(CHARGE.get());}
    }
}
