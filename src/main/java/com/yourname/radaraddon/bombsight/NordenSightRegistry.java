package com.yourname.radaraddon.bombsight;

import com.yourname.radaraddon.munitions.heavy.HeavyBombRegistry;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/** NB-1: new IDs radaraddon:norden_bombsight (block, item, block entity). Listed in the heavy-bomb creative tab. */
public final class NordenSightRegistry {
    private NordenSightRegistry() {}

    public static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, "radaraddon");
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, "radaraddon");
    public static final DeferredRegister<BlockEntityType<?>> BES = DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, "radaraddon");

    public static final RegistryObject<Block> SIGHT = BLOCKS.register("norden_bombsight", () -> new NordenSightBlock(
            BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(2.0F, 6.0F).sound(SoundType.METAL).noOcclusion()));
    public static final RegistryObject<Item> SIGHT_ITEM = ITEMS.register("norden_bombsight", () -> new BlockItem(SIGHT.get(), new Item.Properties()));
    public static final RegistryObject<BlockEntityType<NordenSightBlockEntity>> SIGHT_BE = BES.register("norden_bombsight",
            () -> BlockEntityType.Builder.of(NordenSightBlockEntity::new, SIGHT.get()).build(null));

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        BES.register(bus);
        bus.addListener(NordenSightRegistry::tabs);
    }

    static void tabs(BuildCreativeModeTabContentsEvent e) {
        if (e.getTabKey().equals(HeavyBombRegistry.TAB.getKey())) e.accept(SIGHT_ITEM.get());
    }
}
