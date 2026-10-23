package com.yourname.radaraddon.bread.deco;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** 面包军火库装饰方块。创造标签单独一页，不进主背包。 */
public final class BreadDecoBlocks {

    public static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, "radaraddon");
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, "radaraddon");

    private static final Set<String> IDS = new HashSet<>();
    private static final List<RegistryObject<Item>> TAB = new ArrayList<>();
    private static final List<RegistryObject<Block>> CUTOUT = new ArrayList<>();
    private static final List<RegistryObject<Block>> TRANSLUCENT = new ArrayList<>();
    private static RegistryObject<Item> icon;

    static {
        boot();
    }

    private BreadDecoBlocks() {}

    public static boolean isDeco(String path) {
        return IDS.contains(path);
    }

    public static List<RegistryObject<Block>> cutoutBlocks() {
        return CUTOUT;
    }

    public static List<RegistryObject<Block>> translucentBlocks() {
        return TRANSLUCENT;
    }

    public static CreativeModeTab tab() {
        return CreativeModeTab.builder()
                .withTabsBefore(CreativeModeTabs.SPAWN_EGGS)
                .icon(() -> icon == null ? ItemStack.EMPTY : new ItemStack(icon.get()))
                .title(Component.translatable("itemGroup.radaraddon.bread_deco"))
                .displayItems((params, out) -> {
                    for (RegistryObject<Item> item : TAB) {
                        if (item.isPresent()) out.accept(item.get());
                    }
                })
                .build();
    }

    private static BlockBehaviour.Properties props(SoundType sound, float hard, float boom, int light, boolean ghost) {
        BlockBehaviour.Properties properties = BlockBehaviour.Properties.of()
                .sound(sound)
                .strength(hard, boom)
                .noOcclusion()
                .isRedstoneConductor((state, level, pos) -> false);
        if (ghost) properties = properties.noCollission();
        if (light > 0) {
            int level = light;
            properties = properties.lightLevel(state -> level)
                    .hasPostProcess((state, getter, pos) -> true)
                    .emissiveRendering((state, getter, pos) -> true);
        }
        return properties;
    }

    private static void track(String id, RegistryObject<Block> block, int layer) {
        IDS.add(id);
        RegistryObject<Item> item = ITEMS.register(id, () -> new BlockItem(block.get(), new Item.Properties()));
        TAB.add(item);
        if (icon == null) icon = item;
        if ("frontlightlvse".equals(id)) icon = item;
        if (layer == 1) CUTOUT.add(block);
        else if (layer == 2) TRANSLUCENT.add(block);
    }

    private static void h(String id, SoundType sound, float hard, float boom, int light, boolean ghost, int layer,
                          double[] south, double[] north, double[] east, double[] west) {
        RegistryObject<Block> block = BLOCKS.register(id,
                () -> new BreadDecoBlock(props(sound, hard, boom, light, ghost), south, north, east, west));
        track(id, block, layer);
    }

    private static void face(String id, SoundType sound, float hard, float boom, int light, boolean ghost, int layer) {
        RegistryObject<Block> block = BLOCKS.register(id,
                () -> new BreadDecoFaceBlock(props(sound, hard, boom, light, ghost)));
        track(id, block, layer);
    }

    private static void boot() {
        h("supply_pallet", SoundType.WOOD, 2F, 3F, 0, false, 1, SupplyPalletShape.SOUTH, SupplyPalletShape.NORTH, SupplyPalletShape.EAST, SupplyPalletShape.WEST);
        h("frontlightlvse", SoundType.METAL, 1F, 6F, 15, false, 0, new double[]{2, 0, -6.15, 14, 8, 2}, new double[]{2, 0, 14, 14, 8, 22.15}, new double[]{-6.15, 0, 2, 2, 8, 14}, new double[]{14, 0, 2, 22.15, 8, 14});
        h("frontlightrightlvse", SoundType.METAL, 1F, 6F, 15, false, 0, new double[]{2, 0, -6.15, 14, 8, 2}, new double[]{2, 0, 14, 14, 8, 22.15}, new double[]{-6.15, 0, 2, 2, 8, 14}, new double[]{14, 0, 2, 22.15, 8, 14});
        h("frontlightrightshase", SoundType.METAL, 1F, 6F, 15, false, 0, new double[]{2, 0, -6.15, 14, 8, 2}, new double[]{2, 0, 14, 14, 8, 22.15}, new double[]{-6.15, 0, 2, 2, 8, 14}, new double[]{14, 0, 2, 22.15, 8, 14});
        h("frontlightshase", SoundType.METAL, 1F, 6F, 15, false, 0, new double[]{2, 0, -6.15, 14, 8, 2}, new double[]{2, 0, 14, 14, 8, 22.15}, new double[]{-6.15, 0, 2, 2, 8, 14}, new double[]{14, 0, 2, 22.15, 8, 14});
        h("l_1frontlightlvse", SoundType.METAL, 1F, 6F, 15, false, 0, new double[]{2, 0, -4.15, 14, 8, 4}, new double[]{2, 0, 12, 14, 8, 20.15}, new double[]{-4.15, 0, 2, 4, 8, 14}, new double[]{12, 0, 2, 20.15, 8, 14});
        h("l_1frontlightrightlvse", SoundType.METAL, 1F, 6F, 15, false, 0, new double[]{2, 0, -4.15, 14, 8, 4}, new double[]{2, 0, 12, 14, 8, 20.15}, new double[]{-4.15, 0, 2, 4, 8, 14}, new double[]{12, 0, 2, 20.15, 8, 14});
        h("l_1frontlightrightshase", SoundType.METAL, 1F, 6F, 15, false, 0, new double[]{2, 0, -4.15, 14, 8, 4}, new double[]{2, 0, 12, 14, 8, 20.15}, new double[]{-4.15, 0, 2, 4, 8, 14}, new double[]{12, 0, 2, 20.15, 8, 14});
        h("l_1frontlightshase", SoundType.METAL, 1F, 6F, 15, false, 0, new double[]{2, 0, -4.15, 14, 8, 4}, new double[]{2, 0, 12, 14, 8, 20.15}, new double[]{-4.15, 0, 2, 4, 8, 14}, new double[]{12, 0, 2, 20.15, 8, 14});
        h("l_2frontlightlvse", SoundType.METAL, 1F, 6F, 15, false, 0, new double[]{2, 0, -2.15, 14, 8, 6}, new double[]{2, 0, 10, 14, 8, 18.15}, new double[]{-2.15, 0, 2, 6, 8, 14}, new double[]{10, 0, 2, 18.15, 8, 14});
        h("l_2frontlightrightlvse", SoundType.METAL, 1F, 6F, 15, false, 0, new double[]{2, 0, -2.15, 14, 8, 6}, new double[]{2, 0, 10, 14, 8, 18.15}, new double[]{-2.15, 0, 2, 6, 8, 14}, new double[]{10, 0, 2, 18.15, 8, 14});
        h("l_2frontlightrightshase", SoundType.METAL, 1F, 6F, 15, false, 0, new double[]{2, 0, -2.15, 14, 8, 6}, new double[]{2, 0, 10, 14, 8, 18.15}, new double[]{-2.15, 0, 2, 6, 8, 14}, new double[]{10, 0, 2, 18.15, 8, 14});
        h("l_2frontlightshase", SoundType.METAL, 1F, 6F, 15, false, 0, new double[]{2, 0, -2.15, 14, 8, 6}, new double[]{2, 0, 10, 14, 8, 18.15}, new double[]{-2.15, 0, 2, 6, 8, 14}, new double[]{10, 0, 2, 18.15, 8, 14});
        h("l_3frontlightlvse", SoundType.METAL, 1F, 6F, 15, false, 0, new double[]{2, 0, -0.15, 14, 8, 8}, new double[]{2, 0, 8, 14, 8, 16.15}, new double[]{-0.15, 0, 2, 8, 8, 14}, new double[]{8, 0, 2, 16.15, 8, 14});
        h("l_3frontlightrightlvse", SoundType.METAL, 1F, 6F, 15, false, 0, new double[]{2, 0, -0.15, 14, 8, 8}, new double[]{2, 0, 8, 14, 8, 16.15}, new double[]{-0.15, 0, 2, 8, 8, 14}, new double[]{8, 0, 2, 16.15, 8, 14});
        h("l_3frontlightrightshase", SoundType.METAL, 1F, 6F, 15, false, 0, new double[]{2, 0, -0.15, 14, 8, 8}, new double[]{2, 0, 8, 14, 8, 16.15}, new double[]{-0.15, 0, 2, 8, 8, 14}, new double[]{8, 0, 2, 16.15, 8, 14});
        h("l_3frontlightshase", SoundType.METAL, 1F, 6F, 15, false, 0, new double[]{2, 0, -0.15, 14, 8, 8}, new double[]{2, 0, 8, 14, 8, 16.15}, new double[]{-0.15, 0, 2, 8, 8, 14}, new double[]{8, 0, 2, 16.15, 8, 14});
        h("l_4frontlight", SoundType.METAL, 1F, 6F, 15, false, 0, new double[]{2, 0, 1.85, 14, 8, 10}, new double[]{2, 0, 6, 14, 8, 14.15}, new double[]{1.85, 0, 2, 10, 8, 14}, new double[]{6, 0, 2, 14.15, 8, 14});
        h("l_4frontlightrightlvse", SoundType.METAL, 1F, 6F, 15, false, 0, new double[]{2, 0, 1.85, 14, 8, 10}, new double[]{2, 0, 6, 14, 8, 14.15}, new double[]{1.85, 0, 2, 10, 8, 14}, new double[]{6, 0, 2, 14.15, 8, 14});
        h("l_4frontlightrightshase", SoundType.METAL, 1F, 6F, 15, false, 0, new double[]{2, 0, 1.85, 14, 8, 10}, new double[]{2, 0, 6, 14, 8, 14.15}, new double[]{1.85, 0, 2, 10, 8, 14}, new double[]{6, 0, 2, 14.15, 8, 14});
        h("l_4frontlightshase", SoundType.METAL, 1F, 6F, 15, false, 0, new double[]{2, 0, 1.85, 14, 8, 10}, new double[]{2, 0, 6, 14, 8, 14.15}, new double[]{1.85, 0, 2, 10, 8, 14}, new double[]{6, 0, 2, 14.15, 8, 14});
        h("l_5frontlightlvse", SoundType.METAL, 1F, 6F, 15, false, 0, new double[]{2, 0, 3.85, 14, 8, 12}, new double[]{2, 0, 4, 14, 8, 12.15}, new double[]{3.85, 0, 2, 12, 8, 14}, new double[]{4, 0, 2, 12.15, 8, 14});
        h("l_5frontlightrightlvse", SoundType.METAL, 1F, 6F, 15, false, 0, new double[]{2, 0, 3.85, 14, 8, 12}, new double[]{2, 0, 4, 14, 8, 12.15}, new double[]{3.85, 0, 2, 12, 8, 14}, new double[]{4, 0, 2, 12.15, 8, 14});
        h("l_5frontlightrightshase", SoundType.METAL, 1F, 6F, 15, false, 0, new double[]{2, 0, 3.85, 14, 8, 12}, new double[]{2, 0, 4, 14, 8, 12.15}, new double[]{3.85, 0, 2, 12, 8, 14}, new double[]{4, 0, 2, 12.15, 8, 14});
        h("l_5frontlightshase", SoundType.METAL, 1F, 6F, 15, false, 0, new double[]{2, 0, 3.85, 14, 8, 12}, new double[]{2, 0, 4, 14, 8, 12.15}, new double[]{3.85, 0, 2, 12, 8, 14}, new double[]{4, 0, 2, 12.15, 8, 14});
        h("l_6frontlightlvse", SoundType.METAL, 1F, 6F, 15, false, 0, new double[]{2, 0, 5.85, 14, 8, 14}, new double[]{2, 0, 2, 14, 8, 10.15}, new double[]{5.85, 0, 2, 14, 8, 14}, new double[]{2, 0, 2, 10.15, 8, 14});
        h("l_6frontlightrightlvse", SoundType.METAL, 1F, 6F, 15, false, 0, new double[]{2, 0, 5.85, 14, 8, 14}, new double[]{2, 0, 2, 14, 8, 10.15}, new double[]{5.85, 0, 2, 14, 8, 14}, new double[]{2, 0, 2, 10.15, 8, 14});
        h("l_6frontlightrightshase", SoundType.METAL, 1F, 6F, 15, false, 0, new double[]{2, 0, 5.85, 14, 8, 14}, new double[]{2, 0, 2, 14, 8, 10.15}, new double[]{5.85, 0, 2, 14, 8, 14}, new double[]{2, 0, 2, 10.15, 8, 14});
        h("l_6frontlightshase", SoundType.METAL, 1F, 6F, 15, false, 0, new double[]{2, 0, 5.85, 14, 8, 14}, new double[]{2, 0, 2, 14, 8, 10.15}, new double[]{5.85, 0, 2, 14, 8, 14}, new double[]{2, 0, 2, 10.15, 8, 14});
        h("l_7frontlightlvse", SoundType.METAL, 1F, 6F, 15, false, 0, new double[]{2, 0, 7.85, 14, 8, 16}, new double[]{2, 0, 0, 14, 8, 8.15}, new double[]{7.85, 0, 2, 16, 8, 14}, new double[]{0, 0, 2, 8.15, 8, 14});
        h("l_7frontlightrightlvse", SoundType.METAL, 1F, 6F, 15, false, 0, new double[]{2, 0, 7.85, 14, 8, 16}, new double[]{2, 0, 0, 14, 8, 8.15}, new double[]{7.85, 0, 2, 16, 8, 14}, new double[]{0, 0, 2, 8.15, 8, 14});
        h("l_7frontlightrightshase", SoundType.METAL, 1F, 6F, 15, false, 0, new double[]{2, 0, 7.85, 14, 8, 16}, new double[]{2, 0, 0, 14, 8, 8.15}, new double[]{7.85, 0, 2, 16, 8, 14}, new double[]{0, 0, 2, 8.15, 8, 14});
        h("l_7frontlightshase", SoundType.METAL, 1F, 6F, 15, false, 0, new double[]{2, 0, 7.85, 14, 8, 16}, new double[]{2, 0, 0, 14, 8, 8.15}, new double[]{7.85, 0, 2, 16, 8, 14}, new double[]{0, 0, 2, 8.15, 8, 14});
        h("backlightlvse", SoundType.METAL, 1F, 6F, 15, false, 1, new double[]{3, 0, 0, 13, 1, 3, 3, 5, 0, 13, 6, 3, 13, 0, 0, 14, 6, 3, 2, 0, 0, 3, 6, 3, 2.9, 1, 0, 8.1, 5, 3, 7.9, 1, 0, 13.1, 5, 3}, new double[]{3, 0, 13, 13, 1, 16, 3, 5, 13, 13, 6, 16, 2, 0, 13, 3, 6, 16, 13, 0, 13, 14, 6, 16, 7.9, 1, 13, 13.1, 5, 16, 2.9, 1, 13, 8.1, 5, 16}, new double[]{0, 0, 3, 3, 1, 13, 0, 5, 3, 3, 6, 13, 0, 0, 2, 3, 6, 3, 0, 0, 13, 3, 6, 14, 0, 1, 7.9, 3, 5, 13.1, 0, 1, 2.9, 3, 5, 8.1}, new double[]{13, 0, 3, 16, 1, 13, 13, 5, 3, 16, 6, 13, 13, 0, 13, 16, 6, 14, 13, 0, 2, 16, 6, 3, 13, 1, 2.9, 16, 5, 8.1, 13, 1, 7.9, 16, 5, 13.1});
        h("backlightrightlvse", SoundType.METAL, 1F, 6F, 15, false, 1, new double[]{3, 0, 0, 13, 1, 3, 3, 5, 0, 13, 6, 3, 13, 0, 0, 14, 6, 3, 2, 0, 0, 3, 6, 3, 2.9, 1, 0, 8.1, 5, 3, 7.9, 1, 0, 13.1, 5, 3}, new double[]{3, 0, 13, 13, 1, 16, 3, 5, 13, 13, 6, 16, 2, 0, 13, 3, 6, 16, 13, 0, 13, 14, 6, 16, 7.9, 1, 13, 13.1, 5, 16, 2.9, 1, 13, 8.1, 5, 16}, new double[]{0, 0, 3, 3, 1, 13, 0, 5, 3, 3, 6, 13, 0, 0, 2, 3, 6, 3, 0, 0, 13, 3, 6, 14, 0, 1, 7.9, 3, 5, 13.1, 0, 1, 2.9, 3, 5, 8.1}, new double[]{13, 0, 3, 16, 1, 13, 13, 5, 3, 16, 6, 13, 13, 0, 13, 16, 6, 14, 13, 0, 2, 16, 6, 3, 13, 1, 2.9, 16, 5, 8.1, 13, 1, 7.9, 16, 5, 13.1});
        h("backlightrightshase", SoundType.METAL, 1F, 6F, 15, false, 1, new double[]{3, 0, 0, 13, 1, 3, 3, 5, 0, 13, 6, 3, 13, 0, 0, 14, 6, 3, 2, 0, 0, 3, 6, 3, 2.9, 1, 0, 8.1, 5, 3, 7.9, 1, 0, 13.1, 5, 3}, new double[]{3, 0, 13, 13, 1, 16, 3, 5, 13, 13, 6, 16, 2, 0, 13, 3, 6, 16, 13, 0, 13, 14, 6, 16, 7.9, 1, 13, 13.1, 5, 16, 2.9, 1, 13, 8.1, 5, 16}, new double[]{0, 0, 3, 3, 1, 13, 0, 5, 3, 3, 6, 13, 0, 0, 2, 3, 6, 3, 0, 0, 13, 3, 6, 14, 0, 1, 7.9, 3, 5, 13.1, 0, 1, 2.9, 3, 5, 8.1}, new double[]{13, 0, 3, 16, 1, 13, 13, 5, 3, 16, 6, 13, 13, 0, 13, 16, 6, 14, 13, 0, 2, 16, 6, 3, 13, 1, 2.9, 16, 5, 8.1, 13, 1, 7.9, 16, 5, 13.1});
        h("backlightshase", SoundType.METAL, 1F, 6F, 15, false, 1, new double[]{3, 0, 0, 13, 1, 3, 3, 5, 0, 13, 6, 3, 13, 0, 0, 14, 6, 3, 2, 0, 0, 3, 6, 3, 2.9, 1, 0, 8.1, 5, 3, 7.9, 1, 0, 13.1, 5, 3}, new double[]{3, 0, 13, 13, 1, 16, 3, 5, 13, 13, 6, 16, 2, 0, 13, 3, 6, 16, 13, 0, 13, 14, 6, 16, 7.9, 1, 13, 13.1, 5, 16, 2.9, 1, 13, 8.1, 5, 16}, new double[]{0, 0, 3, 3, 1, 13, 0, 5, 3, 3, 6, 13, 0, 0, 2, 3, 6, 3, 0, 0, 13, 3, 6, 14, 0, 1, 7.9, 3, 5, 13.1, 0, 1, 2.9, 3, 5, 8.1}, new double[]{13, 0, 3, 16, 1, 13, 13, 5, 3, 16, 6, 13, 13, 0, 13, 16, 6, 14, 13, 0, 2, 16, 6, 3, 13, 1, 2.9, 16, 5, 8.1, 13, 1, 7.9, 16, 5, 13.1});
        h("h_1backlightlvse", SoundType.METAL, 1F, 6F, 15, false, 1, new double[]{3, 2, 0, 13, 3, 3, 3, 7, 0, 13, 8, 3, 13, 2, 0, 14, 8, 3, 2, 2, 0, 3, 8, 3, 2.9, 3, 0, 8.1, 7, 3, 7.9, 3, 0, 13.1, 7, 3}, new double[]{3, 2, 13, 13, 3, 16, 3, 7, 13, 13, 8, 16, 2, 2, 13, 3, 8, 16, 13, 2, 13, 14, 8, 16, 7.9, 3, 13, 13.1, 7, 16, 2.9, 3, 13, 8.1, 7, 16}, new double[]{0, 2, 3, 3, 3, 13, 0, 7, 3, 3, 8, 13, 0, 2, 2, 3, 8, 3, 0, 2, 13, 3, 8, 14, 0, 3, 7.9, 3, 7, 13.1, 0, 3, 2.9, 3, 7, 8.1}, new double[]{13, 2, 3, 16, 3, 13, 13, 7, 3, 16, 8, 13, 13, 2, 13, 16, 8, 14, 13, 2, 2, 16, 8, 3, 13, 3, 2.9, 16, 7, 8.1, 13, 3, 7.9, 16, 7, 13.1});
        h("h_1backlightrightlvse", SoundType.METAL, 1F, 6F, 15, false, 1, new double[]{3, 2, 0, 13, 3, 3, 3, 7, 0, 13, 8, 3, 13, 2, 0, 14, 8, 3, 2, 2, 0, 3, 8, 3, 2.9, 3, 0, 8.1, 7, 3, 7.9, 3, 0, 13.1, 7, 3}, new double[]{3, 2, 13, 13, 3, 16, 3, 7, 13, 13, 8, 16, 2, 2, 13, 3, 8, 16, 13, 2, 13, 14, 8, 16, 7.9, 3, 13, 13.1, 7, 16, 2.9, 3, 13, 8.1, 7, 16}, new double[]{0, 2, 3, 3, 3, 13, 0, 7, 3, 3, 8, 13, 0, 2, 2, 3, 8, 3, 0, 2, 13, 3, 8, 14, 0, 3, 7.9, 3, 7, 13.1, 0, 3, 2.9, 3, 7, 8.1}, new double[]{13, 2, 3, 16, 3, 13, 13, 7, 3, 16, 8, 13, 13, 2, 13, 16, 8, 14, 13, 2, 2, 16, 8, 3, 13, 3, 2.9, 16, 7, 8.1, 13, 3, 7.9, 16, 7, 13.1});
        h("h_1backlightrightshase", SoundType.METAL, 1F, 6F, 15, false, 1, new double[]{3, 2, 0, 13, 3, 3, 3, 7, 0, 13, 8, 3, 13, 2, 0, 14, 8, 3, 2, 2, 0, 3, 8, 3, 2.9, 3, 0, 8.1, 7, 3, 7.9, 3, 0, 13.1, 7, 3}, new double[]{3, 2, 13, 13, 3, 16, 3, 7, 13, 13, 8, 16, 2, 2, 13, 3, 8, 16, 13, 2, 13, 14, 8, 16, 7.9, 3, 13, 13.1, 7, 16, 2.9, 3, 13, 8.1, 7, 16}, new double[]{0, 2, 3, 3, 3, 13, 0, 7, 3, 3, 8, 13, 0, 2, 2, 3, 8, 3, 0, 2, 13, 3, 8, 14, 0, 3, 7.9, 3, 7, 13.1, 0, 3, 2.9, 3, 7, 8.1}, new double[]{13, 2, 3, 16, 3, 13, 13, 7, 3, 16, 8, 13, 13, 2, 13, 16, 8, 14, 13, 2, 2, 16, 8, 3, 13, 3, 2.9, 16, 7, 8.1, 13, 3, 7.9, 16, 7, 13.1});
        h("h_1backlightshase", SoundType.METAL, 1F, 6F, 15, false, 1, new double[]{3, 2, 0, 13, 3, 3, 3, 7, 0, 13, 8, 3, 13, 2, 0, 14, 8, 3, 2, 2, 0, 3, 8, 3, 2.9, 3, 0, 8.1, 7, 3, 7.9, 3, 0, 13.1, 7, 3}, new double[]{3, 2, 13, 13, 3, 16, 3, 7, 13, 13, 8, 16, 2, 2, 13, 3, 8, 16, 13, 2, 13, 14, 8, 16, 7.9, 3, 13, 13.1, 7, 16, 2.9, 3, 13, 8.1, 7, 16}, new double[]{0, 2, 3, 3, 3, 13, 0, 7, 3, 3, 8, 13, 0, 2, 2, 3, 8, 3, 0, 2, 13, 3, 8, 14, 0, 3, 7.9, 3, 7, 13.1, 0, 3, 2.9, 3, 7, 8.1}, new double[]{13, 2, 3, 16, 3, 13, 13, 7, 3, 16, 8, 13, 13, 2, 13, 16, 8, 14, 13, 2, 2, 16, 8, 3, 13, 3, 2.9, 16, 7, 8.1, 13, 3, 7.9, 16, 7, 13.1});
        h("h_2backlightlvse", SoundType.METAL, 1F, 6F, 15, false, 1, new double[]{3, 4, 0, 13, 5, 3, 3, 9, 0, 13, 10, 3, 13, 4, 0, 14, 10, 3, 2, 4, 0, 3, 10, 3, 2.9, 5, 0, 8.1, 9, 3, 7.9, 5, 0, 13.1, 9, 3}, new double[]{3, 4, 13, 13, 5, 16, 3, 9, 13, 13, 10, 16, 2, 4, 13, 3, 10, 16, 13, 4, 13, 14, 10, 16, 7.9, 5, 13, 13.1, 9, 16, 2.9, 5, 13, 8.1, 9, 16}, new double[]{0, 4, 3, 3, 5, 13, 0, 9, 3, 3, 10, 13, 0, 4, 2, 3, 10, 3, 0, 4, 13, 3, 10, 14, 0, 5, 7.9, 3, 9, 13.1, 0, 5, 2.9, 3, 9, 8.1}, new double[]{13, 4, 3, 16, 5, 13, 13, 9, 3, 16, 10, 13, 13, 4, 13, 16, 10, 14, 13, 4, 2, 16, 10, 3, 13, 5, 2.9, 16, 9, 8.1, 13, 5, 7.9, 16, 9, 13.1});
        h("h_2backlightrightlvse", SoundType.METAL, 1F, 6F, 15, false, 1, new double[]{3, 4, 0, 13, 5, 3, 3, 9, 0, 13, 10, 3, 13, 4, 0, 14, 10, 3, 2, 4, 0, 3, 10, 3, 2.9, 5, 0, 8.1, 9, 3, 7.9, 5, 0, 13.1, 9, 3}, new double[]{3, 4, 13, 13, 5, 16, 3, 9, 13, 13, 10, 16, 2, 4, 13, 3, 10, 16, 13, 4, 13, 14, 10, 16, 7.9, 5, 13, 13.1, 9, 16, 2.9, 5, 13, 8.1, 9, 16}, new double[]{0, 4, 3, 3, 5, 13, 0, 9, 3, 3, 10, 13, 0, 4, 2, 3, 10, 3, 0, 4, 13, 3, 10, 14, 0, 5, 7.9, 3, 9, 13.1, 0, 5, 2.9, 3, 9, 8.1}, new double[]{13, 4, 3, 16, 5, 13, 13, 9, 3, 16, 10, 13, 13, 4, 13, 16, 10, 14, 13, 4, 2, 16, 10, 3, 13, 5, 2.9, 16, 9, 8.1, 13, 5, 7.9, 16, 9, 13.1});
        h("h_2backlightrightshase", SoundType.METAL, 1F, 6F, 15, false, 1, new double[]{3, 4, 0, 13, 5, 3, 3, 9, 0, 13, 10, 3, 13, 4, 0, 14, 10, 3, 2, 4, 0, 3, 10, 3, 2.9, 5, 0, 8.1, 9, 3, 7.9, 5, 0, 13.1, 9, 3}, new double[]{3, 4, 13, 13, 5, 16, 3, 9, 13, 13, 10, 16, 2, 4, 13, 3, 10, 16, 13, 4, 13, 14, 10, 16, 7.9, 5, 13, 13.1, 9, 16, 2.9, 5, 13, 8.1, 9, 16}, new double[]{0, 4, 3, 3, 5, 13, 0, 9, 3, 3, 10, 13, 0, 4, 2, 3, 10, 3, 0, 4, 13, 3, 10, 14, 0, 5, 7.9, 3, 9, 13.1, 0, 5, 2.9, 3, 9, 8.1}, new double[]{13, 4, 3, 16, 5, 13, 13, 9, 3, 16, 10, 13, 13, 4, 13, 16, 10, 14, 13, 4, 2, 16, 10, 3, 13, 5, 2.9, 16, 9, 8.1, 13, 5, 7.9, 16, 9, 13.1});
        h("h_2backlightshase", SoundType.METAL, 1F, 6F, 15, false, 1, new double[]{3, 4, 0, 13, 5, 3, 3, 9, 0, 13, 10, 3, 13, 4, 0, 14, 10, 3, 2, 4, 0, 3, 10, 3, 2.9, 5, 0, 8.1, 9, 3, 7.9, 5, 0, 13.1, 9, 3}, new double[]{3, 4, 13, 13, 5, 16, 3, 9, 13, 13, 10, 16, 2, 4, 13, 3, 10, 16, 13, 4, 13, 14, 10, 16, 7.9, 5, 13, 13.1, 9, 16, 2.9, 5, 13, 8.1, 9, 16}, new double[]{0, 4, 3, 3, 5, 13, 0, 9, 3, 3, 10, 13, 0, 4, 2, 3, 10, 3, 0, 4, 13, 3, 10, 14, 0, 5, 7.9, 3, 9, 13.1, 0, 5, 2.9, 3, 9, 8.1}, new double[]{13, 4, 3, 16, 5, 13, 13, 9, 3, 16, 10, 13, 13, 4, 13, 16, 10, 14, 13, 4, 2, 16, 10, 3, 13, 5, 2.9, 16, 9, 8.1, 13, 5, 7.9, 16, 9, 13.1});
        h("h_3backlightlvse", SoundType.METAL, 1F, 6F, 15, false, 1, new double[]{3, 6, 0, 13, 7, 3, 3, 11, 0, 13, 12, 3, 13, 6, 0, 14, 12, 3, 2, 6, 0, 3, 12, 3, 2.9, 7, 0, 8.1, 11, 3, 7.9, 7, 0, 13.1, 11, 3}, new double[]{3, 6, 13, 13, 7, 16, 3, 11, 13, 13, 12, 16, 2, 6, 13, 3, 12, 16, 13, 6, 13, 14, 12, 16, 7.9, 7, 13, 13.1, 11, 16, 2.9, 7, 13, 8.1, 11, 16}, new double[]{0, 6, 3, 3, 7, 13, 0, 11, 3, 3, 12, 13, 0, 6, 2, 3, 12, 3, 0, 6, 13, 3, 12, 14, 0, 7, 7.9, 3, 11, 13.1, 0, 7, 2.9, 3, 11, 8.1}, new double[]{13, 6, 3, 16, 7, 13, 13, 11, 3, 16, 12, 13, 13, 6, 13, 16, 12, 14, 13, 6, 2, 16, 12, 3, 13, 7, 2.9, 16, 11, 8.1, 13, 7, 7.9, 16, 11, 13.1});
        h("h_3backlightrightlvse", SoundType.METAL, 1F, 6F, 15, false, 1, new double[]{3, 6, 0, 13, 7, 3, 3, 11, 0, 13, 12, 3, 13, 6, 0, 14, 12, 3, 2, 6, 0, 3, 12, 3, 2.9, 7, 0, 8.1, 11, 3, 7.9, 7, 0, 13.1, 11, 3}, new double[]{3, 6, 13, 13, 7, 16, 3, 11, 13, 13, 12, 16, 2, 6, 13, 3, 12, 16, 13, 6, 13, 14, 12, 16, 7.9, 7, 13, 13.1, 11, 16, 2.9, 7, 13, 8.1, 11, 16}, new double[]{0, 6, 3, 3, 7, 13, 0, 11, 3, 3, 12, 13, 0, 6, 2, 3, 12, 3, 0, 6, 13, 3, 12, 14, 0, 7, 7.9, 3, 11, 13.1, 0, 7, 2.9, 3, 11, 8.1}, new double[]{13, 6, 3, 16, 7, 13, 13, 11, 3, 16, 12, 13, 13, 6, 13, 16, 12, 14, 13, 6, 2, 16, 12, 3, 13, 7, 2.9, 16, 11, 8.1, 13, 7, 7.9, 16, 11, 13.1});
        h("h_3backlightrightshase", SoundType.METAL, 1F, 6F, 15, false, 1, new double[]{3, 6, 0, 13, 7, 3, 3, 11, 0, 13, 12, 3, 13, 6, 0, 14, 12, 3, 2, 6, 0, 3, 12, 3, 2.9, 7, 0, 8.1, 11, 3, 7.9, 7, 0, 13.1, 11, 3}, new double[]{3, 6, 13, 13, 7, 16, 3, 11, 13, 13, 12, 16, 2, 6, 13, 3, 12, 16, 13, 6, 13, 14, 12, 16, 7.9, 7, 13, 13.1, 11, 16, 2.9, 7, 13, 8.1, 11, 16}, new double[]{0, 6, 3, 3, 7, 13, 0, 11, 3, 3, 12, 13, 0, 6, 2, 3, 12, 3, 0, 6, 13, 3, 12, 14, 0, 7, 7.9, 3, 11, 13.1, 0, 7, 2.9, 3, 11, 8.1}, new double[]{13, 6, 3, 16, 7, 13, 13, 11, 3, 16, 12, 13, 13, 6, 13, 16, 12, 14, 13, 6, 2, 16, 12, 3, 13, 7, 2.9, 16, 11, 8.1, 13, 7, 7.9, 16, 11, 13.1});
        h("h_3backlightshase", SoundType.METAL, 1F, 6F, 15, false, 1, new double[]{3, 6, 0, 13, 7, 3, 3, 11, 0, 13, 12, 3, 13, 6, 0, 14, 12, 3, 2, 6, 0, 3, 12, 3, 2.9, 7, 0, 8.1, 11, 3, 7.9, 7, 0, 13.1, 11, 3}, new double[]{3, 6, 13, 13, 7, 16, 3, 11, 13, 13, 12, 16, 2, 6, 13, 3, 12, 16, 13, 6, 13, 14, 12, 16, 7.9, 7, 13, 13.1, 11, 16, 2.9, 7, 13, 8.1, 11, 16}, new double[]{0, 6, 3, 3, 7, 13, 0, 11, 3, 3, 12, 13, 0, 6, 2, 3, 12, 3, 0, 6, 13, 3, 12, 14, 0, 7, 7.9, 3, 11, 13.1, 0, 7, 2.9, 3, 11, 8.1}, new double[]{13, 6, 3, 16, 7, 13, 13, 11, 3, 16, 12, 13, 13, 6, 13, 16, 12, 14, 13, 6, 2, 16, 12, 3, 13, 7, 2.9, 16, 11, 8.1, 13, 7, 7.9, 16, 11, 13.1});
        h("h_4backlightlvse", SoundType.METAL, 1F, 6F, 15, false, 1, new double[]{3, 8, 0, 13, 9, 3, 3, 13, 0, 13, 14, 3, 13, 8, 0, 14, 14, 3, 2, 8, 0, 3, 14, 3, 2.9, 9, 0, 8.1, 13, 3, 7.9, 9, 0, 13.1, 13, 3}, new double[]{3, 8, 13, 13, 9, 16, 3, 13, 13, 13, 14, 16, 2, 8, 13, 3, 14, 16, 13, 8, 13, 14, 14, 16, 7.9, 9, 13, 13.1, 13, 16, 2.9, 9, 13, 8.1, 13, 16}, new double[]{0, 8, 3, 3, 9, 13, 0, 13, 3, 3, 14, 13, 0, 8, 2, 3, 14, 3, 0, 8, 13, 3, 14, 14, 0, 9, 7.9, 3, 13, 13.1, 0, 9, 2.9, 3, 13, 8.1}, new double[]{13, 8, 3, 16, 9, 13, 13, 13, 3, 16, 14, 13, 13, 8, 13, 16, 14, 14, 13, 8, 2, 16, 14, 3, 13, 9, 2.9, 16, 13, 8.1, 13, 9, 7.9, 16, 13, 13.1});
        h("h_4backlightrightlvse", SoundType.METAL, 1F, 6F, 15, false, 1, new double[]{3, 8, 0, 13, 9, 3, 3, 13, 0, 13, 14, 3, 13, 8, 0, 14, 14, 3, 2, 8, 0, 3, 14, 3, 2.9, 9, 0, 8.1, 13, 3, 7.9, 9, 0, 13.1, 13, 3}, new double[]{3, 8, 13, 13, 9, 16, 3, 13, 13, 13, 14, 16, 2, 8, 13, 3, 14, 16, 13, 8, 13, 14, 14, 16, 7.9, 9, 13, 13.1, 13, 16, 2.9, 9, 13, 8.1, 13, 16}, new double[]{0, 8, 3, 3, 9, 13, 0, 13, 3, 3, 14, 13, 0, 8, 2, 3, 14, 3, 0, 8, 13, 3, 14, 14, 0, 9, 7.9, 3, 13, 13.1, 0, 9, 2.9, 3, 13, 8.1}, new double[]{13, 8, 3, 16, 9, 13, 13, 13, 3, 16, 14, 13, 13, 8, 13, 16, 14, 14, 13, 8, 2, 16, 14, 3, 13, 9, 2.9, 16, 13, 8.1, 13, 9, 7.9, 16, 13, 13.1});
        h("h_4backlightrightshase", SoundType.METAL, 1F, 6F, 15, false, 1, new double[]{3, 8, 0, 13, 9, 3, 3, 13, 0, 13, 14, 3, 13, 8, 0, 14, 14, 3, 2, 8, 0, 3, 14, 3, 2.9, 9, 0, 8.1, 13, 3, 7.9, 9, 0, 13.1, 13, 3}, new double[]{3, 8, 13, 13, 9, 16, 3, 13, 13, 13, 14, 16, 2, 8, 13, 3, 14, 16, 13, 8, 13, 14, 14, 16, 7.9, 9, 13, 13.1, 13, 16, 2.9, 9, 13, 8.1, 13, 16}, new double[]{0, 8, 3, 3, 9, 13, 0, 13, 3, 3, 14, 13, 0, 8, 2, 3, 14, 3, 0, 8, 13, 3, 14, 14, 0, 9, 7.9, 3, 13, 13.1, 0, 9, 2.9, 3, 13, 8.1}, new double[]{13, 8, 3, 16, 9, 13, 13, 13, 3, 16, 14, 13, 13, 8, 13, 16, 14, 14, 13, 8, 2, 16, 14, 3, 13, 9, 2.9, 16, 13, 8.1, 13, 9, 7.9, 16, 13, 13.1});
        h("h_4backlightshase", SoundType.METAL, 1F, 6F, 15, false, 1, new double[]{3, 8, 0, 13, 9, 3, 3, 13, 0, 13, 14, 3, 13, 8, 0, 14, 14, 3, 2, 8, 0, 3, 14, 3, 2.9, 9, 0, 8.1, 13, 3, 7.9, 9, 0, 13.1, 13, 3}, new double[]{3, 8, 13, 13, 9, 16, 3, 13, 13, 13, 14, 16, 2, 8, 13, 3, 14, 16, 13, 8, 13, 14, 14, 16, 7.9, 9, 13, 13.1, 13, 16, 2.9, 9, 13, 8.1, 13, 16}, new double[]{0, 8, 3, 3, 9, 13, 0, 13, 3, 3, 14, 13, 0, 8, 2, 3, 14, 3, 0, 8, 13, 3, 14, 14, 0, 9, 7.9, 3, 13, 13.1, 0, 9, 2.9, 3, 13, 8.1}, new double[]{13, 8, 3, 16, 9, 13, 13, 13, 3, 16, 14, 13, 13, 8, 13, 16, 14, 14, 13, 8, 2, 16, 14, 3, 13, 9, 2.9, 16, 13, 8.1, 13, 9, 7.9, 16, 13, 13.1});
        h("h_5backlightlvse", SoundType.METAL, 1F, 6F, 15, false, 1, new double[]{3, 10, 0, 13, 11, 3, 3, 15, 0, 13, 16, 3, 13, 10, 0, 14, 16, 3, 2, 10, 0, 3, 16, 3, 2.9, 11, 0, 8.1, 15, 3, 7.9, 11, 0, 13.1, 15, 3}, new double[]{3, 10, 13, 13, 11, 16, 3, 15, 13, 13, 16, 16, 2, 10, 13, 3, 16, 16, 13, 10, 13, 14, 16, 16, 7.9, 11, 13, 13.1, 15, 16, 2.9, 11, 13, 8.1, 15, 16}, new double[]{0, 10, 3, 3, 11, 13, 0, 15, 3, 3, 16, 13, 0, 10, 2, 3, 16, 3, 0, 10, 13, 3, 16, 14, 0, 11, 7.9, 3, 15, 13.1, 0, 11, 2.9, 3, 15, 8.1}, new double[]{13, 10, 3, 16, 11, 13, 13, 15, 3, 16, 16, 13, 13, 10, 13, 16, 16, 14, 13, 10, 2, 16, 16, 3, 13, 11, 2.9, 16, 15, 8.1, 13, 11, 7.9, 16, 15, 13.1});
        h("h_5backlightrightlvse", SoundType.METAL, 1F, 6F, 15, false, 1, new double[]{3, 10, 0, 13, 11, 3, 3, 15, 0, 13, 16, 3, 13, 10, 0, 14, 16, 3, 2, 10, 0, 3, 16, 3, 2.9, 11, 0, 8.1, 15, 3, 7.9, 11, 0, 13.1, 15, 3}, new double[]{3, 10, 13, 13, 11, 16, 3, 15, 13, 13, 16, 16, 2, 10, 13, 3, 16, 16, 13, 10, 13, 14, 16, 16, 7.9, 11, 13, 13.1, 15, 16, 2.9, 11, 13, 8.1, 15, 16}, new double[]{0, 10, 3, 3, 11, 13, 0, 15, 3, 3, 16, 13, 0, 10, 2, 3, 16, 3, 0, 10, 13, 3, 16, 14, 0, 11, 7.9, 3, 15, 13.1, 0, 11, 2.9, 3, 15, 8.1}, new double[]{13, 10, 3, 16, 11, 13, 13, 15, 3, 16, 16, 13, 13, 10, 13, 16, 16, 14, 13, 10, 2, 16, 16, 3, 13, 11, 2.9, 16, 15, 8.1, 13, 11, 7.9, 16, 15, 13.1});
        h("h_5backlightrightshase", SoundType.METAL, 1F, 6F, 15, false, 1, new double[]{3, 10, 0, 13, 11, 3, 3, 15, 0, 13, 16, 3, 13, 10, 0, 14, 16, 3, 2, 10, 0, 3, 16, 3, 2.9, 11, 0, 8.1, 15, 3, 7.9, 11, 0, 13.1, 15, 3}, new double[]{3, 10, 13, 13, 11, 16, 3, 15, 13, 13, 16, 16, 2, 10, 13, 3, 16, 16, 13, 10, 13, 14, 16, 16, 7.9, 11, 13, 13.1, 15, 16, 2.9, 11, 13, 8.1, 15, 16}, new double[]{0, 10, 3, 3, 11, 13, 0, 15, 3, 3, 16, 13, 0, 10, 2, 3, 16, 3, 0, 10, 13, 3, 16, 14, 0, 11, 7.9, 3, 15, 13.1, 0, 11, 2.9, 3, 15, 8.1}, new double[]{13, 10, 3, 16, 11, 13, 13, 15, 3, 16, 16, 13, 13, 10, 13, 16, 16, 14, 13, 10, 2, 16, 16, 3, 13, 11, 2.9, 16, 15, 8.1, 13, 11, 7.9, 16, 15, 13.1});
        h("h_5backlightshase", SoundType.METAL, 1F, 6F, 15, false, 1, new double[]{3, 10, 0, 13, 11, 3, 3, 15, 0, 13, 16, 3, 13, 10, 0, 14, 16, 3, 2, 10, 0, 3, 16, 3, 2.9, 11, 0, 8.1, 15, 3, 7.9, 11, 0, 13.1, 15, 3}, new double[]{3, 10, 13, 13, 11, 16, 3, 15, 13, 13, 16, 16, 2, 10, 13, 3, 16, 16, 13, 10, 13, 14, 16, 16, 7.9, 11, 13, 13.1, 15, 16, 2.9, 11, 13, 8.1, 15, 16}, new double[]{0, 10, 3, 3, 11, 13, 0, 15, 3, 3, 16, 13, 0, 10, 2, 3, 16, 3, 0, 10, 13, 3, 16, 14, 0, 11, 7.9, 3, 15, 13.1, 0, 11, 2.9, 3, 15, 8.1}, new double[]{13, 10, 3, 16, 11, 13, 13, 15, 3, 16, 16, 13, 13, 10, 13, 16, 16, 14, 13, 10, 2, 16, 16, 3, 13, 11, 2.9, 16, 15, 8.1, 13, 11, 7.9, 16, 15, 13.1});
        h("lightbeltblue", SoundType.METAL, 1F, 5F, 5, true, 0, new double[]{0, 0, 0, 16, 2, 1}, new double[]{0, 0, 15, 16, 2, 16}, new double[]{0, 0, 0, 1, 2, 16}, new double[]{15, 0, 0, 16, 2, 16});
        h("lightbeltblue_2", SoundType.METAL, 1F, 5F, 5, true, 0, new double[]{0, 2, 0, 16, 4, 1}, new double[]{0, 2, 15, 16, 4, 16}, new double[]{0, 2, 0, 1, 4, 16}, new double[]{15, 2, 0, 16, 4, 16});
        h("lightbeltblue_3", SoundType.METAL, 1F, 5F, 5, true, 0, new double[]{0, 4, 0, 16, 6, 1}, new double[]{0, 4, 15, 16, 6, 16}, new double[]{0, 4, 0, 1, 6, 16}, new double[]{15, 4, 0, 16, 6, 16});
        h("lightbeltblue_4", SoundType.METAL, 1F, 5F, 5, true, 0, new double[]{0, 6, 0, 16, 8, 1}, new double[]{0, 6, 15, 16, 8, 16}, new double[]{0, 6, 0, 1, 8, 16}, new double[]{15, 6, 0, 16, 8, 16});
        h("lightbeltblue_5", SoundType.METAL, 1F, 5F, 5, true, 0, new double[]{0, 8, 0, 16, 10, 1}, new double[]{0, 8, 15, 16, 10, 16}, new double[]{0, 8, 0, 1, 10, 16}, new double[]{15, 8, 0, 16, 10, 16});
        h("lightbeltblue_6", SoundType.METAL, 1F, 5F, 5, true, 0, new double[]{0, 10, 0, 16, 12, 1}, new double[]{0, 10, 15, 16, 12, 16}, new double[]{0, 10, 0, 1, 12, 16}, new double[]{15, 10, 0, 16, 12, 16});
        h("lightbeltblue_7", SoundType.METAL, 1F, 5F, 5, true, 0, new double[]{0, 12, 0, 16, 14, 1}, new double[]{0, 12, 15, 16, 14, 16}, new double[]{0, 12, 0, 1, 14, 16}, new double[]{15, 12, 0, 16, 14, 16});
        h("lightbeltblue_8", SoundType.METAL, 1F, 5F, 5, true, 0, new double[]{0, 14, 0, 16, 16, 1}, new double[]{0, 14, 15, 16, 16, 16}, new double[]{0, 14, 0, 1, 16, 16}, new double[]{15, 14, 0, 16, 16, 16});
        h("lightbeltgreen", SoundType.METAL, 1F, 5F, 5, true, 0, new double[]{0, 0, 0, 16, 2, 1}, new double[]{0, 0, 15, 16, 2, 16}, new double[]{0, 0, 0, 1, 2, 16}, new double[]{15, 0, 0, 16, 2, 16});
        h("lightbeltgreen_2", SoundType.METAL, 1F, 5F, 5, true, 0, new double[]{0, 2, 0, 16, 4, 1}, new double[]{0, 2, 15, 16, 4, 16}, new double[]{0, 2, 0, 1, 4, 16}, new double[]{15, 2, 0, 16, 4, 16});
        h("lightbeltgreen_3", SoundType.METAL, 1F, 5F, 5, true, 0, new double[]{0, 4, 0, 16, 6, 1}, new double[]{0, 4, 15, 16, 6, 16}, new double[]{0, 4, 0, 1, 6, 16}, new double[]{15, 4, 0, 16, 6, 16});
        h("lightbeltgreen_4", SoundType.METAL, 1F, 5F, 5, true, 0, new double[]{0, 6, 0, 16, 8, 1}, new double[]{0, 6, 15, 16, 8, 16}, new double[]{0, 6, 0, 1, 8, 16}, new double[]{15, 6, 0, 16, 8, 16});
        h("lightbeltgreen_5", SoundType.METAL, 1F, 5F, 5, true, 0, new double[]{0, 8, 0, 16, 10, 1}, new double[]{0, 8, 15, 16, 10, 16}, new double[]{0, 8, 0, 1, 10, 16}, new double[]{15, 8, 0, 16, 10, 16});
        h("lightbeltgreen_6", SoundType.METAL, 1F, 5F, 5, true, 0, new double[]{0, 10, 0, 16, 12, 1}, new double[]{0, 10, 15, 16, 12, 16}, new double[]{0, 10, 0, 1, 12, 16}, new double[]{15, 10, 0, 16, 12, 16});
        h("lightbeltgreen_7", SoundType.METAL, 1F, 5F, 5, true, 0, new double[]{0, 12, 0, 16, 14, 1}, new double[]{0, 12, 15, 16, 14, 16}, new double[]{0, 12, 0, 1, 14, 16}, new double[]{15, 12, 0, 16, 14, 16});
        h("lightbeltgreen_8", SoundType.METAL, 1F, 5F, 5, true, 0, new double[]{0, 14, 0, 16, 16, 1}, new double[]{0, 14, 15, 16, 16, 16}, new double[]{0, 14, 0, 1, 16, 16}, new double[]{15, 14, 0, 16, 16, 16});
        h("lightbeltred", SoundType.METAL, 1F, 5F, 5, true, 0, new double[]{0, 0, 0, 16, 2, 1}, new double[]{0, 0, 15, 16, 2, 16}, new double[]{0, 0, 0, 1, 2, 16}, new double[]{15, 0, 0, 16, 2, 16});
        h("lightbeltred_2", SoundType.METAL, 1F, 5F, 5, true, 0, new double[]{0, 2, 0, 16, 4, 1}, new double[]{0, 2, 15, 16, 4, 16}, new double[]{0, 2, 0, 1, 4, 16}, new double[]{15, 2, 0, 16, 4, 16});
        h("lightbeltred_3", SoundType.METAL, 1F, 5F, 5, true, 0, new double[]{0, 4, 0, 16, 6, 1}, new double[]{0, 4, 15, 16, 6, 16}, new double[]{0, 4, 0, 1, 6, 16}, new double[]{15, 4, 0, 16, 6, 16});
        h("lightbeltred_4", SoundType.METAL, 1F, 5F, 5, true, 0, new double[]{0, 6, 0, 16, 8, 1}, new double[]{0, 6, 15, 16, 8, 16}, new double[]{0, 6, 0, 1, 8, 16}, new double[]{15, 6, 0, 16, 8, 16});
        h("lightbeltred_5", SoundType.METAL, 1F, 5F, 5, true, 0, new double[]{0, 8, 0, 16, 10, 1}, new double[]{0, 8, 15, 16, 10, 16}, new double[]{0, 8, 0, 1, 10, 16}, new double[]{15, 8, 0, 16, 10, 16});
        h("lightbeltred_6", SoundType.METAL, 1F, 5F, 5, true, 0, new double[]{0, 10, 0, 16, 12, 1}, new double[]{0, 10, 15, 16, 12, 16}, new double[]{0, 10, 0, 1, 12, 16}, new double[]{15, 10, 0, 16, 12, 16});
        h("lightbeltred_7", SoundType.METAL, 1F, 5F, 5, true, 0, new double[]{0, 12, 0, 16, 14, 1}, new double[]{0, 12, 15, 16, 14, 16}, new double[]{0, 12, 0, 1, 14, 16}, new double[]{15, 12, 0, 16, 14, 16});
        h("lightbeltred_8", SoundType.METAL, 1F, 5F, 5, true, 0, new double[]{0, 14, 0, 16, 16, 1}, new double[]{0, 14, 15, 16, 16, 16}, new double[]{0, 14, 0, 1, 16, 16}, new double[]{15, 14, 0, 16, 16, 16});
        h("backlightarmourblack", SoundType.METAL, 1F, 6F, 0, false, 0, new double[]{0, 0, 0, 16, 16, 16}, new double[]{0, 0, 0, 16, 16, 16}, new double[]{0, 0, 0, 16, 16, 16}, new double[]{0, 0, 0, 16, 16, 16});
        h("backlightarmourblue", SoundType.METAL, 1F, 6F, 0, false, 0, new double[]{0, 0, 0, 16, 16, 16}, new double[]{0, 0, 0, 16, 16, 16}, new double[]{0, 0, 0, 16, 16, 16}, new double[]{0, 0, 0, 16, 16, 16});
        h("backlightarmourbrown", SoundType.METAL, 1F, 6F, 0, false, 0, new double[]{0, 0, 0, 16, 16, 16}, new double[]{0, 0, 0, 16, 16, 16}, new double[]{0, 0, 0, 16, 16, 16}, new double[]{0, 0, 0, 16, 16, 16});
        h("backlightarmourchartreuse", SoundType.METAL, 1F, 6F, 0, false, 0, new double[]{0, 0, 0, 16, 16, 16}, new double[]{0, 0, 0, 16, 16, 16}, new double[]{0, 0, 0, 16, 16, 16}, new double[]{0, 0, 0, 16, 16, 16});
        h("backlightarmourdarkchartreuse", SoundType.METAL, 1F, 6F, 0, false, 0, new double[]{0, 0, 0, 16, 16, 16}, new double[]{0, 0, 0, 16, 16, 16}, new double[]{0, 0, 0, 16, 16, 16}, new double[]{0, 0, 0, 16, 16, 16});
        h("backlightarmourdarksand", SoundType.METAL, 1F, 6F, 0, false, 0, new double[]{0, 0, 0, 16, 16, 16}, new double[]{0, 0, 0, 16, 16, 16}, new double[]{0, 0, 0, 16, 16, 16}, new double[]{0, 0, 0, 16, 16, 16});
        h("backlightarmourdirt", SoundType.METAL, 1F, 6F, 0, false, 0, new double[]{0, 0, 0, 16, 16, 16}, new double[]{0, 0, 0, 16, 16, 16}, new double[]{0, 0, 0, 16, 16, 16}, new double[]{0, 0, 0, 16, 16, 16});
        h("backlightarmourgray", SoundType.METAL, 1F, 6F, 0, false, 0, new double[]{0, 0, 0, 16, 16, 16}, new double[]{0, 0, 0, 16, 16, 16}, new double[]{0, 0, 0, 16, 16, 16}, new double[]{0, 0, 0, 16, 16, 16});
        h("backlightarmourgraygreen", SoundType.METAL, 1F, 6F, 0, false, 0, new double[]{0, 0, 0, 16, 16, 16}, new double[]{0, 0, 0, 16, 16, 16}, new double[]{0, 0, 0, 16, 16, 16}, new double[]{0, 0, 0, 16, 16, 16});
        h("backlightarmourgreen", SoundType.METAL, 1F, 6F, 0, false, 0, new double[]{0, 0, 0, 16, 16, 16}, new double[]{0, 0, 0, 16, 16, 16}, new double[]{0, 0, 0, 16, 16, 16}, new double[]{0, 0, 0, 16, 16, 16});
        h("backlightarmourlightblue", SoundType.METAL, 1F, 6F, 0, false, 0, new double[]{0, 0, 0, 16, 16, 16}, new double[]{0, 0, 0, 16, 16, 16}, new double[]{0, 0, 0, 16, 16, 16}, new double[]{0, 0, 0, 16, 16, 16});
        h("backlightarmourlightgray", SoundType.METAL, 1F, 6F, 0, false, 0, new double[]{0, 0, 0, 16, 16, 16}, new double[]{0, 0, 0, 16, 16, 16}, new double[]{0, 0, 0, 16, 16, 16}, new double[]{0, 0, 0, 16, 16, 16});
        h("backlightarmourlightgreen", SoundType.METAL, 1F, 6F, 0, false, 0, new double[]{0, 0, 0, 16, 16, 16}, new double[]{0, 0, 0, 16, 16, 16}, new double[]{0, 0, 0, 16, 16, 16}, new double[]{0, 0, 0, 16, 16, 16});
        h("backlightarmoursand", SoundType.METAL, 1F, 6F, 0, false, 0, new double[]{0, 0, 0, 16, 16, 16}, new double[]{0, 0, 0, 16, 16, 16}, new double[]{0, 0, 0, 16, 16, 16}, new double[]{0, 0, 0, 16, 16, 16});
        h("backlightarmourwhite", SoundType.METAL, 1F, 6F, 0, false, 0, new double[]{0, 0, 0, 16, 16, 16}, new double[]{0, 0, 0, 16, 16, 16}, new double[]{0, 0, 0, 16, 16, 16}, new double[]{0, 0, 0, 16, 16, 16});
        h("ironcrosssign", SoundType.SNOW, 1F, 10F, 0, true, 1, new double[]{0, 0, 0, 16, 16, 1}, new double[]{0, 0, 15, 16, 16, 16}, new double[]{0, 0, 0, 1, 16, 16}, new double[]{15, 0, 0, 16, 16, 16});
        h("ironcrosssign_2", SoundType.SNOW, 1F, 10F, 0, true, 1, new double[]{0, 0, 0, 16, 16, 1}, new double[]{0, 0, 15, 16, 16, 16}, new double[]{0, 0, 0, 1, 16, 16}, new double[]{15, 0, 0, 16, 16, 16});
        h("pla_sign", SoundType.SNOW, 1F, 10F, 0, true, 1, new double[]{0, 0, 0, 16, 16, 1}, new double[]{0, 0, 15, 16, 16, 16}, new double[]{0, 0, 0, 1, 16, 16}, new double[]{15, 0, 0, 16, 16, 16});
        h("pla_sign_2", SoundType.SNOW, 1F, 10F, 0, true, 1, new double[]{0, 0, 0, 16, 16, 1}, new double[]{0, 0, 15, 16, 16, 16}, new double[]{0, 0, 0, 1, 16, 16}, new double[]{15, 0, 0, 16, 16, 16});
        h("pla_sign_3", SoundType.SNOW, 1F, 10F, 0, true, 1, new double[]{0, 0, 0, 16, 16, 1}, new double[]{0, 0, 15, 16, 16, 16}, new double[]{0, 0, 0, 1, 16, 16}, new double[]{15, 0, 0, 16, 16, 16});
        h("pla_sign_4", SoundType.SNOW, 1F, 10F, 0, true, 1, new double[]{0, 0, 0, 16, 16, 1}, new double[]{0, 0, 15, 16, 16, 16}, new double[]{0, 0, 0, 1, 16, 16}, new double[]{15, 0, 0, 16, 16, 16});
        h("france_air_force", SoundType.SNOW, 1F, 10F, 0, true, 1, new double[]{0, 0, 0, 16, 16, 1}, new double[]{0, 0, 15, 16, 16, 16}, new double[]{0, 0, 0, 1, 16, 16}, new double[]{15, 0, 0, 16, 16, 16});
        h("uk_air_force", SoundType.SNOW, 1F, 10F, 0, true, 1, new double[]{0, 0, 0, 16, 16, 1}, new double[]{0, 0, 15, 16, 16, 16}, new double[]{0, 0, 0, 1, 16, 16}, new double[]{15, 0, 0, 16, 16, 16});
        h("usa_air_force", SoundType.SNOW, 1F, 10F, 0, true, 1, new double[]{0, 0, 0, 16, 16, 1}, new double[]{0, 0, 15, 16, 16, 16}, new double[]{0, 0, 0, 1, 16, 16}, new double[]{15, 0, 0, 16, 16, 16});
        h("usa_air_force_2", SoundType.SNOW, 1F, 10F, 0, true, 1, new double[]{0, 0, 0, 16, 16, 1}, new double[]{0, 0, 15, 16, 16, 16}, new double[]{0, 0, 0, 1, 16, 16}, new double[]{15, 0, 0, 16, 16, 16});
        h("victory_day_mark", SoundType.SNOW, 1F, 10F, 0, true, 1, new double[]{0, 0, 0, 16, 16, 1}, new double[]{0, 0, 15, 16, 16, 16}, new double[]{0, 0, 0, 1, 16, 16}, new double[]{15, 0, 0, 16, 16, 16});
        h("redstar", SoundType.SNOW, 1F, 10F, 0, true, 1, new double[]{0, 0, 0, 16, 16, 1}, new double[]{0, 0, 15, 16, 16, 16}, new double[]{0, 0, 0, 1, 16, 16}, new double[]{15, 0, 0, 16, 16, 16});
        h("whitestar", SoundType.SNOW, 1F, 10F, 0, true, 1, new double[]{0, 0, 0, 16, 16, 1}, new double[]{0, 0, 15, 16, 16, 16}, new double[]{0, 0, 0, 1, 16, 16}, new double[]{15, 0, 0, 16, 16, 16});
        h("france_flag", SoundType.SNOW, 1F, 10F, 0, true, 1, new double[]{0, 0, 0, 16, 16, 1}, new double[]{0, 0, 15, 16, 16, 16}, new double[]{0, 0, 0, 1, 16, 16}, new double[]{15, 0, 0, 16, 16, 16});
        h("russia_flag", SoundType.SNOW, 1F, 10F, 0, true, 1, new double[]{0, 0, 0, 16, 16, 1}, new double[]{0, 0, 15, 16, 16, 16}, new double[]{0, 0, 0, 1, 16, 16}, new double[]{15, 0, 0, 16, 16, 16});
        h("u_sflag", SoundType.SNOW, 1F, 10F, 0, true, 1, new double[]{0, 0, 0, 16, 16, 1}, new double[]{0, 0, 15, 16, 16, 16}, new double[]{0, 0, 0, 1, 16, 16}, new double[]{15, 0, 0, 16, 16, 16});
        h("uk_flag", SoundType.SNOW, 1F, 10F, 0, true, 1, new double[]{0, 0, 0, 16, 16, 1}, new double[]{0, 0, 15, 16, 16, 16}, new double[]{0, 0, 0, 1, 16, 16}, new double[]{15, 0, 0, 16, 16, 16});
        h("white_0", SoundType.SNOW, 0.5F, 10F, 0, true, 1, new double[]{0, 0, 0, 16, 16, 1}, new double[]{0, 0, 15, 16, 16, 16}, new double[]{0, 0, 0, 1, 16, 16}, new double[]{15, 0, 0, 16, 16, 16});
        h("white_1", SoundType.SNOW, 0.5F, 10F, 0, true, 1, new double[]{0, 0, 0, 16, 16, 1}, new double[]{0, 0, 15, 16, 16, 16}, new double[]{0, 0, 0, 1, 16, 16}, new double[]{15, 0, 0, 16, 16, 16});
        h("white_2", SoundType.SNOW, 0.5F, 10F, 0, true, 1, new double[]{0, 0, 0, 16, 16, 1}, new double[]{0, 0, 15, 16, 16, 16}, new double[]{0, 0, 0, 1, 16, 16}, new double[]{15, 0, 0, 16, 16, 16});
        h("white_3", SoundType.SNOW, 0.5F, 10F, 0, true, 1, new double[]{0, 0, 0, 16, 16, 1}, new double[]{0, 0, 15, 16, 16, 16}, new double[]{0, 0, 0, 1, 16, 16}, new double[]{15, 0, 0, 16, 16, 16});
        h("white_4", SoundType.SNOW, 0.5F, 10F, 0, true, 1, new double[]{0, 0, 0, 16, 16, 1}, new double[]{0, 0, 15, 16, 16, 16}, new double[]{0, 0, 0, 1, 16, 16}, new double[]{15, 0, 0, 16, 16, 16});
        h("white_5", SoundType.SNOW, 0.5F, 10F, 0, true, 1, new double[]{0, 0, 0, 16, 16, 1}, new double[]{0, 0, 15, 16, 16, 16}, new double[]{0, 0, 0, 1, 16, 16}, new double[]{15, 0, 0, 16, 16, 16});
        h("white_6", SoundType.SNOW, 0.5F, 10F, 0, true, 1, new double[]{0, 0, 0, 16, 16, 1}, new double[]{0, 0, 15, 16, 16, 16}, new double[]{0, 0, 0, 1, 16, 16}, new double[]{15, 0, 0, 16, 16, 16});
        h("white_7", SoundType.SNOW, 0.5F, 10F, 0, true, 1, new double[]{0, 0, 0, 16, 16, 1}, new double[]{0, 0, 15, 16, 16, 16}, new double[]{0, 0, 0, 1, 16, 16}, new double[]{15, 0, 0, 16, 16, 16});
        h("white_8", SoundType.SNOW, 0.5F, 10F, 0, true, 1, new double[]{0, 0, 0, 16, 16, 1}, new double[]{0, 0, 15, 16, 16, 16}, new double[]{0, 0, 0, 1, 16, 16}, new double[]{15, 0, 0, 16, 16, 16});
        h("white_9", SoundType.SNOW, 0.5F, 10F, 0, true, 1, new double[]{0, 0, 0, 16, 16, 1}, new double[]{0, 0, 15, 16, 16, 16}, new double[]{0, 0, 0, 1, 16, 16}, new double[]{15, 0, 0, 16, 16, 16});
        h("sandbag_1", SoundType.SAND, 0.5F, 8F, 0, false, 0, new double[]{0, 0, 0, 16, 4, 8}, new double[]{0, 0, 8, 16, 4, 16}, new double[]{0, 0, 0, 8, 4, 16}, new double[]{8, 0, 0, 16, 4, 16});
        h("sandbag_10", SoundType.SAND, 0.5F, 8F, 0, false, 0, new double[]{0, 0, 0, 16, 12, 8}, new double[]{0, 0, 8, 16, 12, 16}, new double[]{0, 0, 0, 8, 12, 16}, new double[]{8, 0, 0, 16, 12, 16});
        h("sandbag_11", SoundType.SAND, 0.5F, 8F, 0, false, 0, new double[]{0, 0, 0, 16, 12, 8}, new double[]{0, 0, 8, 16, 12, 16}, new double[]{0, 0, 0, 8, 12, 16}, new double[]{8, 0, 0, 16, 12, 16});
        h("sandbag_12", SoundType.SAND, 0.5F, 8F, 0, false, 0, new double[]{0, 0, 0, 16, 16, 8}, new double[]{0, 0, 8, 16, 16, 16}, new double[]{0, 0, 0, 8, 16, 16}, new double[]{8, 0, 0, 16, 16, 16});
        h("sandbag_13", SoundType.SAND, 0.5F, 8F, 0, false, 0, new double[]{0, 0, 0, 16, 8, 8}, new double[]{0, 0, 8, 16, 8, 16}, new double[]{0, 0, 0, 8, 8, 16}, new double[]{8, 0, 0, 16, 8, 16});
        h("sandbag_14", SoundType.SAND, 0.5F, 8F, 0, false, 0, new double[]{0, 0, 0, 16, 12, 8}, new double[]{0, 0, 8, 16, 12, 16}, new double[]{0, 0, 0, 8, 12, 16}, new double[]{8, 0, 0, 16, 12, 16});
        h("sandbag_15", SoundType.SAND, 0.5F, 8F, 0, false, 0, new double[]{0, 0, 0, 16, 16, 8}, new double[]{0, 0, 8, 16, 16, 16}, new double[]{0, 0, 0, 8, 16, 16}, new double[]{8, 0, 0, 16, 16, 16});
        h("sandbag_16", SoundType.SAND, 0.5F, 8F, 0, false, 0, new double[]{0, 0, 0, 16, 16, 8}, new double[]{0, 0, 8, 16, 16, 16}, new double[]{0, 0, 0, 8, 16, 16}, new double[]{8, 0, 0, 16, 16, 16});
        h("sandbag_17", SoundType.SAND, 0.5F, 8F, 0, false, 0, new double[]{0, 0, 0, 16, 8, 16, 0, 8, 0, 16, 16, 8}, new double[]{0, 0, 0, 16, 8, 16, 0, 8, 8, 16, 16, 16}, new double[]{0, 0, 0, 16, 8, 16, 0, 8, 0, 8, 16, 16}, new double[]{0, 0, 0, 16, 8, 16, 8, 8, 0, 16, 16, 16});
        h("sandbag_18", SoundType.SAND, 0.5F, 8F, 0, false, 0, new double[]{0, 0, 0, 16, 8, 16, 0, 8, 0, 16, 16, 8}, new double[]{0, 0, 0, 16, 8, 16, 0, 8, 8, 16, 16, 16}, new double[]{0, 0, 0, 16, 8, 16, 0, 8, 0, 8, 16, 16}, new double[]{0, 0, 0, 16, 8, 16, 8, 8, 0, 16, 16, 16});
        h("sandbag_19", SoundType.SAND, 0.5F, 8F, 0, false, 0, new double[]{0, 0, 8, 16, 4, 16, 0, 0, 0, 16, 16, 8}, new double[]{0, 0, 0, 16, 4, 8, 0, 0, 8, 16, 16, 16}, new double[]{8, 0, 0, 16, 4, 16, 0, 0, 0, 8, 16, 16}, new double[]{0, 0, 0, 8, 4, 16, 8, 0, 0, 16, 16, 16});
        h("sandbag_2", SoundType.SAND, 0.5F, 8F, 0, false, 0, new double[]{0, 0, 0, 16, 4, 8}, new double[]{0, 0, 8, 16, 4, 16}, new double[]{0, 0, 0, 8, 4, 16}, new double[]{8, 0, 0, 16, 4, 16});
        h("sandbag_20", SoundType.SAND, 0.5F, 8F, 0, false, 0, new double[]{0, 0, 0, 16, 12, 8}, new double[]{0, 0, 8, 16, 12, 16}, new double[]{0, 0, 0, 8, 12, 16}, new double[]{8, 0, 0, 16, 12, 16});
        h("sandbag_21", SoundType.SAND, 0.5F, 8F, 0, false, 0, new double[]{0, 0, 0, 16, 4, 16}, new double[]{0, 0, 0, 16, 4, 16}, new double[]{0, 0, 0, 16, 4, 16}, new double[]{0, 0, 0, 16, 4, 16});
        h("sandbag_22", SoundType.SAND, 0.5F, 8F, 0, false, 0, new double[]{0, 0, 0, 16, 8, 16}, new double[]{0, 0, 0, 16, 8, 16}, new double[]{0, 0, 0, 16, 8, 16}, new double[]{0, 0, 0, 16, 8, 16});
        h("sandbag_23", SoundType.SAND, 0.5F, 8F, 0, false, 0, new double[]{0, 0, 0, 16, 12, 16}, new double[]{0, 0, 0, 16, 12, 16}, new double[]{0, 0, 0, 16, 12, 16}, new double[]{0, 0, 0, 16, 12, 16});
        h("sandbag_24", SoundType.SAND, 0.5F, 8F, 0, false, 0, new double[]{0, 0, 0, 16, 16, 16}, new double[]{0, 0, 0, 16, 16, 16}, new double[]{0, 0, 0, 16, 16, 16}, new double[]{0, 0, 0, 16, 16, 16});
        h("sandbag_3", SoundType.SAND, 0.5F, 8F, 0, false, 0, new double[]{0, 0, 0, 16, 12, 8}, new double[]{0, 0, 8, 16, 12, 16}, new double[]{0, 0, 0, 8, 12, 16}, new double[]{8, 0, 0, 16, 12, 16});
        h("sandbag_4", SoundType.SAND, 0.5F, 8F, 0, false, 0, new double[]{0, 0, 0, 16, 4, 8, 0, 8, 0, 16, 12, 8}, new double[]{0, 0, 8, 16, 4, 16, 0, 8, 8, 16, 12, 16}, new double[]{0, 0, 0, 8, 4, 16, 0, 8, 0, 8, 12, 16}, new double[]{8, 0, 0, 16, 4, 16, 8, 8, 0, 16, 12, 16});
        h("sandbag_5", SoundType.SAND, 0.5F, 8F, 0, false, 0, new double[]{0, 0, 0, 16, 4, 8, 0, 4, 0, 16, 8, 8, 0, 12, 0, 16, 16, 8}, new double[]{0, 0, 8, 16, 4, 16, 0, 4, 8, 16, 8, 16, 0, 12, 8, 16, 16, 16}, new double[]{0, 0, 0, 8, 4, 16, 0, 4, 0, 8, 8, 16, 0, 12, 0, 8, 16, 16}, new double[]{8, 0, 0, 16, 4, 16, 8, 4, 0, 16, 8, 16, 8, 12, 0, 16, 16, 16});
        h("sandbag_6", SoundType.SAND, 0.5F, 8F, 0, false, 0, new double[]{0, 0, 0, 16, 12, 8}, new double[]{0, 0, 8, 16, 12, 16}, new double[]{0, 0, 0, 8, 12, 16}, new double[]{8, 0, 0, 16, 12, 16});
        h("sandbag_7", SoundType.SAND, 0.5F, 8F, 0, false, 0, new double[]{0, 0, 0, 16, 16, 8}, new double[]{0, 0, 8, 16, 16, 16}, new double[]{0, 0, 0, 8, 16, 16}, new double[]{8, 0, 0, 16, 16, 16});
        h("sandbag_8", SoundType.SAND, 0.5F, 8F, 0, false, 0, new double[]{0, 0, 0, 16, 12, 8}, new double[]{0, 0, 8, 16, 12, 16}, new double[]{0, 0, 0, 8, 12, 16}, new double[]{8, 0, 0, 16, 12, 16});
        h("sandbag_9", SoundType.SAND, 0.5F, 8F, 0, false, 0, new double[]{0, 0, 0, 16, 12, 8}, new double[]{0, 0, 8, 16, 12, 16}, new double[]{0, 0, 0, 8, 12, 16}, new double[]{8, 0, 0, 16, 12, 16});
        h("bulletshelldeco", SoundType.METAL, 0.5F, 1F, 0, true, 0, new double[]{0, 0, 0, 16, 1, 16}, new double[]{0, 0, 0, 16, 1, 16}, new double[]{0, 0, 0, 16, 1, 16}, new double[]{0, 0, 0, 16, 1, 16});
        h("shelldecoblock_1", SoundType.METAL, 1F, 10F, 0, false, 0, new double[]{0, 0, 0, 16, 16, 16}, new double[]{0, 0, 0, 16, 16, 16}, new double[]{0, 0, 0, 16, 16, 16}, new double[]{0, 0, 0, 16, 16, 16});
        h("shelldecoblock_10", SoundType.METAL, 1F, 10F, 0, false, 0, new double[]{0, 0, 0, 16, 16, 16}, new double[]{0, 0, 0, 16, 16, 16}, new double[]{0, 0, 0, 16, 16, 16}, new double[]{0, 0, 0, 16, 16, 16});
        h("shelldecoblock_2", SoundType.METAL, 1F, 10F, 0, false, 0, new double[]{0, 0, 0, 16, 8, 16}, new double[]{0, 0, 0, 16, 8, 16}, new double[]{0, 0, 0, 16, 8, 16}, new double[]{0, 0, 0, 16, 8, 16});
        h("shelldecoblock_3", SoundType.METAL, 1F, 10F, 0, false, 0, new double[]{0, 0, 0, 16, 10, 16}, new double[]{0, 0, 0, 16, 10, 16}, new double[]{0, 0, 0, 16, 10, 16}, new double[]{0, 0, 0, 16, 10, 16});
        h("shelldecoblock_4", SoundType.METAL, 1F, 10F, 0, false, 0, new double[]{9, 0, 10, 14, 17, 15}, new double[]{2, 0, 1, 7, 17, 6}, new double[]{10, 0, 2, 15, 17, 7}, new double[]{1, 0, 9, 6, 17, 14});
        h("shelldecoblock_5", SoundType.METAL, 1F, 10F, 0, false, 0, new double[]{2, 0, 10, 14, 17, 15}, new double[]{2, 0, 1, 14, 17, 6}, new double[]{10, 0, 2, 15, 17, 14}, new double[]{1, 0, 2, 6, 17, 14});
        h("shelldecoblock_6", SoundType.METAL, 1F, 10F, 0, false, 0, new double[]{1, 0, 0, 15, 5, 16}, new double[]{1, 0, 0, 15, 5, 16}, new double[]{0, 0, 1, 16, 5, 15}, new double[]{0, 0, 1, 16, 5, 15});
        h("shelldecoblock_7", SoundType.METAL, 1F, 10F, 0, false, 0, new double[]{0, 0, 0, 16, 10, 16}, new double[]{0, 0, 0, 16, 10, 16}, new double[]{0, 0, 0, 16, 10, 16}, new double[]{0, 0, 0, 16, 10, 16});
        h("shelldecoblock_8", SoundType.METAL, 1F, 10F, 0, false, 0, new double[]{0, 0, 0, 16, 5, 16}, new double[]{0, 0, 0, 16, 5, 16}, new double[]{0, 0, 0, 16, 5, 16}, new double[]{0, 0, 0, 16, 5, 16});
        h("shelldecoblock_9", SoundType.METAL, 1F, 10F, 0, false, 0, new double[]{0, 0, 0, 16, 10, 16}, new double[]{0, 0, 0, 16, 10, 16}, new double[]{0, 0, 0, 16, 10, 16}, new double[]{0, 0, 0, 16, 10, 16});
        face("forestcamo", SoundType.SNOW, 1F, 5F, 0, true, 1);
        face("sandcamo", SoundType.SNOW, 1F, 5F, 0, true, 1);
        face("snowcamo", SoundType.SNOW, 1F, 5F, 0, true, 1);
        h("insideglassarmor", SoundType.GLASS, 0.5F, 0.5F, 0, false, 1, new double[]{0, 0, 0, 16, 16, 2}, new double[]{0, 0, 14, 16, 16, 16}, new double[]{0, 0, 0, 2, 16, 16}, new double[]{14, 0, 0, 16, 16, 16});
        h("insideglassarmorvertical", SoundType.GLASS, 0.5F, 0.5F, 0, false, 0, new double[]{0, 0, 0, 16, 2, 16}, new double[]{0, 0, 0, 16, 2, 16}, new double[]{0, 0, 0, 16, 2, 16}, new double[]{0, 0, 0, 16, 2, 16});
        h("medicalkitsbenti", SoundType.SNOW, 0F, 0.5F, 0, true, 0, new double[]{2, 0, 3, 14, 11, 13}, new double[]{2, 0, 3, 14, 11, 13}, new double[]{3, 0, 2, 13, 11, 14}, new double[]{3, 0, 2, 13, 11, 14});
        h("medicalkitsbenti_1", SoundType.SNOW, 1F, 5F, 0, true, 0, new double[]{2, 0, 3, 14, 11, 13}, new double[]{2, 0, 3, 14, 11, 13}, new double[]{3, 0, 2, 13, 11, 14}, new double[]{3, 0, 2, 13, 11, 14});
        h("medicalkitsbenti_2", SoundType.SNOW, 1F, 5F, 0, true, 0, new double[]{2, 0, 3, 14, 11, 13}, new double[]{2, 0, 3, 14, 11, 13}, new double[]{3, 0, 2, 13, 11, 14}, new double[]{3, 0, 2, 13, 11, 14});
        h("radio", SoundType.METAL, 1F, 10F, 0, false, 0, new double[]{1, 0, 2.5, 15, 15, 13.5}, new double[]{1, 0, 2.5, 15, 15, 13.5}, new double[]{2.5, 0, 1, 13.5, 15, 15}, new double[]{2.5, 0, 1, 13.5, 15, 15});
    }
}
