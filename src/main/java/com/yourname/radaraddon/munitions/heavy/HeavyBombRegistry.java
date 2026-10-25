package com.yourname.radaraddon.munitions.heavy;

import java.util.EnumMap;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/** FAB-3000 / FAB-9000 / GBU-57: bomb items, loaded-rack blocks (no item: they come from the empty rack), one entity. */
public final class HeavyBombRegistry {
    private HeavyBombRegistry() {}

    public static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, "radaraddon");
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, "radaraddon");
    public static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, "radaraddon");
    public static final DeferredRegister<BlockEntityType<?>> BES = DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, "radaraddon");
    public static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, "radaraddon");

    public static final EnumMap<HeavyBombType, RegistryObject<Item>> BOMBS = new EnumMap<>(HeavyBombType.class);
    public static final EnumMap<HeavyBombType, RegistryObject<Block>> RACKS = new EnumMap<>(HeavyBombType.class);

    static {
        for (HeavyBombType t : HeavyBombType.values()) {
            BOMBS.put(t, ITEMS.register(t.id, () -> new HeavyBombItem(t)));
            RACKS.put(t, BLOCKS.register(t.id + "_rack", () -> new HeavyBombRackBlock(t)));
        }
    }

    public static final RegistryObject<EntityType<HeavyBombEntity>> BOMB = ENTITIES.register("heavy_bomb",
            () -> EntityType.Builder.<HeavyBombEntity>of(HeavyBombEntity::new, MobCategory.MISC).sized(.8f, .8f)
                    .clientTrackingRange(24).updateInterval(1).build("heavy_bomb"));
    public static final RegistryObject<BlockEntityType<HeavyBombRackBlockEntity>> RACK_BE = BES.register("heavy_bomb_rack",
            () -> BlockEntityType.Builder.of(HeavyBombRackBlockEntity::new, RACKS.values().stream().map(RegistryObject::get).toArray(Block[]::new)).build(null));
    public static final RegistryObject<CreativeModeTab> TAB = TABS.register("heavy_bombs", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.radaraddon.heavy_bombs"))
            .icon(() -> new ItemStack(BOMBS.get(HeavyBombType.FAB9000).get()))
            .displayItems((params, out) -> BOMBS.values().forEach(i -> out.accept(i.get()))).build());

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        ENTITIES.register(bus);
        BES.register(bus);
        TABS.register(bus);
    }
}
