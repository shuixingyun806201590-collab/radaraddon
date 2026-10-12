package com.yourname.radaraddon.rotor;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraftforge.registries.RegistryObject;

import java.util.EnumMap;
import java.util.Map;

/**
 * Registers all rotor block/item variants; one shared BlockEntityType.
 */
public final class RotorRegistry {
    private RotorRegistry() {}

    public static final Map<RotorKind, RegistryObject<Block>> BLOCKS = new EnumMap<>(RotorKind.class);
    public static final Map<RotorKind, RegistryObject<Item>> ITEMS = new EnumMap<>(RotorKind.class);

    private static BlockBehaviour.Properties props() {
        return BlockBehaviour.Properties.of()
                .mapColor(MapColor.METAL)
                .strength(2.5f, 6.0f)
                .sound(SoundType.METAL)
                .noOcclusion()
                .dynamicShape();
    }

    public static void bootstrap() {
        for (RotorKind kind : RotorKind.values()) {
            RegistryObject<Block> block = RadarAddonMod.BLOCKS.register(kind.id,
                    () -> new HeliRotorBlock(props(), kind));
            BLOCKS.put(kind, block);
            ITEMS.put(kind, RadarAddonMod.ITEMS.register(kind.id,
                    () -> new BlockItem(block.get(), new Item.Properties())));
        }
    }

    /** Call after {@link #bootstrap()} fields are declared — used by HELI_ROTOR_ENTITY supplier. */
    public static Block[] allBlocks() {
        return BLOCKS.values().stream().map(RegistryObject::get).toArray(Block[]::new);
    }

    public static RegistryObject<BlockEntityType<HeliRotorBlockEntity>> createEntityType() {
        return RadarAddonMod.BLOCK_ENTITIES.register("heli_rotor",
                () -> BlockEntityType.Builder.of(
                        (pos, state) -> {
                            RotorKind kind = RotorKind.HELI_2;
                            if (state.getBlock() instanceof HeliRotorBlock hb) kind = hb.kind();
                            return new HeliRotorBlockEntity(pos, state, kind);
                        },
                        allBlocks()).build(null));
    }
}
