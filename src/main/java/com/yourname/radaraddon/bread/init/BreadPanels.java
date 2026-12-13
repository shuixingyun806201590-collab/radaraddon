package com.yourname.radaraddon.bread.init;

import com.yourname.radaraddon.bread.block.BreadStaticFacing;
import com.yourname.radaraddon.bread.block.BreadStaticSpec;
import com.yourname.radaraddon.bread.block.SingleUsePanel;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraftforge.registries.RegistryObject;

public final class BreadPanels {
    private static final List<RegistryObject<Item>> ITEMS = new ArrayList<>();
    private BreadPanels() {}
    public static List<RegistryObject<Item>> items(){ return List.copyOf(ITEMS); }

    public static void init() {
        if (!ITEMS.isEmpty()) return;
        add("heavy_era_lvse", false, 7, 0);
        add("heavy_era_lvse_2", false, 7, 0);
        add("heavy_era_lvse_3", false, 7, 0);
        add("heavy_era_lvse_4", false, 7, 0);
        add("heavy_era_shase", false, 7, 0);
        add("heavy_era_shase_2", false, 7, 0);
        add("heavy_era_shase_3", false, 7, 0);
        add("heavy_era_shase_4", false, 7, 0);
        add("heavy_era_third_lvse", false, 9, 0);
        add("heavy_era_thirdsand", false, 9, 0);
        add("heavy_erasecond_2lvse", false, 6.5, 0);
        add("heavy_erasecond_2shase", false, 6.5, 0);
        add("heavy_erasecond_3lvse", false, 6.5, 0);
        add("heavy_erasecond_3shase", false, 6.5, 0);
        add("heavy_erasecondlvse", false, 6.5, 0);
        add("heavy_erasecondshase", false, 6.5, 0);
        add("light_era_1", false, 2.25, 1.5);
        add("light_era_1shase", false, 2.25, 1.5);
        add("light_era_2", true, 2.25, 1.5);
        add("light_era_2shase", true, 2.25, 1.5);
        add("medium_er_ashase", false, 2.25, 1);
        add("medium_er_ashase_2", true, 2.25, 1);
        add("medium_era", false, 2.25, 1);
        add("medium_era_2", true, 2.25, 1);
    }

    // Local 16px model bounds, rotated with the four blockstate variants.
    private static void add(String id, boolean flat, double depth, double inset) {
        var block = MianbaosModernwarfareModBlocks.REGISTRY.register(id, () -> {
            var spec = BreadStaticSpec.of(BreadStaticFacing.HORIZONTAL).visualEmpty().lightBlock(0).skylight(true);
            double max = 16 - inset;
            if (flat) {
                for (String dir : List.of("north","east","south","west"))
                    spec.shape(dir,inset,0,inset,max,depth,max);
            } else {
                spec.shape("north",inset,0,16-depth,max,16,16)
                    .shape("east",0,0,inset,depth,16,max)
                    .shape("south",inset,0,0,max,16,depth)
                    .shape("west",16-depth,0,inset,16,16,max);
            }
            return new SingleUsePanel(spec);
        });
        ITEMS.add(MianbaosModernwarfareModItems.REGISTRY.register(id,
            () -> new BlockItem(block.get(), new Item.Properties())));
    }
}
