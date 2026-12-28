package com.yourname.radaraddon.factory;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class FactoryBlocks {
    private FactoryBlocks() {}

    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, RadarAddonMod.MOD_ID);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, RadarAddonMod.MOD_ID);
    private static final DeferredRegister<BlockEntityType<?>> ENTITIES =
            DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, RadarAddonMod.MOD_ID);

    public static final RegistryObject<Block> TERMINAL = BLOCKS.register("logistics_dispatch_terminal", DispatchTerminalBlock::new);
    public static final RegistryObject<Block> MATERIALS = BLOCKS.register("industrial_materials", SupplyModuleBlock::new);
    public static final RegistryObject<Block> FUEL = BLOCKS.register("fuel_supply", SupplyModuleBlock::new);
    static final RegistryObject<Block> PART = BLOCKS.register("supply_module_part", SupplyModuleBlock.Part::new);
    static final RegistryObject<BlockEntityType<DispatchTerminalEntity>> DISPATCH = ENTITIES.register(
            "logistics_dispatch_terminal", () -> BlockEntityType.Builder.of(DispatchTerminalEntity::new, TERMINAL.get()).build(null));

    public static final RegistryObject<Item> TERMINAL_ITEM = ITEMS.register("logistics_dispatch_terminal",
            () -> new BlockItem(TERMINAL.get(), new Item.Properties()));
    public static final RegistryObject<Item> MATERIALS_ITEM = ITEMS.register("industrial_materials",
            () -> new SupplyModuleBlock.ModuleItem(MATERIALS.get()));
    public static final RegistryObject<Item> FUEL_ITEM = ITEMS.register("fuel_supply",
            () -> new SupplyModuleBlock.ModuleItem(FUEL.get()));

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        ENTITIES.register(bus);
        MinecraftForge.EVENT_BUS.addListener(FactoryBlocks::shiftRadio);
    }

    // Sneaking with a BlockItem normally bypasses Block.use and places a radio against the terminal.
    private static void shiftRadio(PlayerInteractEvent.RightClickBlock event) {
        var level = event.getLevel();
        if (event.getUseBlock() == Event.Result.DENY || !event.getEntity().isShiftKeyDown()
                || !event.getItemStack().is(RadarAddonMod.TACTICAL_RADIO_ITEM.get())
                || !VS2ReflectionHelper.isLiveMinecraftLevel(level) || !level.hasChunkAt(event.getPos())
                || !level.getBlockState(event.getPos()).is(TERMINAL.get())) return;
        event.setUseBlock(Event.Result.ALLOW);
        event.setUseItem(Event.Result.DENY);
    }
}
