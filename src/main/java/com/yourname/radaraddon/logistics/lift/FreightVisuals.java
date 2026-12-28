package com.yourname.radaraddon.logistics.lift;

import com.yourname.radaraddon.blueprint.CopycatMaterialNbt;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import java.util.Locale;

/** Bundled blueprints only. The moving Create view is built locally, never a live inventory. */
final class FreightVisuals {
    private static final String[] SKIN = {
        "Material", "material", "Item", "item", "ConsumedItem", "consumedItem",
        "material_data", "MaterialData", "MaterialItemStorage", "materialItemStorage",
        "Materials", "materials", "Slots", "slots", "EnableCT", "enableCT", "Connected",
        "Facing", "facing", "Rotation", "Orientation"
    };

    private FreightVisuals() {}

    static CompoundTag read(CompoundTag src) {
        String type = src.getString("id").toLowerCase(Locale.ROOT);
        CompoundTag view = new CompoundTag();
        if (type.contains("copycat") || type.contains("copyfox")) {
            for (String field : SKIN) copy(src, view, field, field);
            // Copycats+ checks the consumed stack on a normal BE load. An empty Item resets
            // even a valid Material to create:copycat_base. Multi-state parts own their stacks.
            if (!view.contains("material_data")) copy(src, view, "MaterialData", "material_data");
            if (!view.contains("EnableCT")) copy(src, view, "enableCT", "EnableCT");
            if (!view.contains("material_data") && !type.contains("multistate")) {
                for (String alias : new String[]{"item", "ConsumedItem", "consumedItem"})
                    if (!view.contains("Item")) copy(src, view, alias, "Item");
                if (!view.contains("Material")) copy(src, view, "material", "Material");
                if (!view.contains("Material", Tag.TAG_COMPOUND) || !view.contains("Item", Tag.TAG_COMPOUND)) {
                    var state = CopycatMaterialNbt.primaryOf(CopycatMaterialNbt.parse(view));
                    if (state != null && !state.isAir()) {
                        if (!view.contains("Material", Tag.TAG_COMPOUND))
                            view.put("Material", NbtUtils.writeBlockState(state));
                        var stack = new ItemStack(state.getBlock());
                        if (!view.contains("Item") && !stack.isEmpty()) view.put("Item", stack.save(new CompoundTag()));
                    }
                }
            }
        } else if (type.equals("radaraddon:heli_rotor") || type.equals("radaraddon:car_tire")) {
            copy(src, view, "Integrity", "Integrity");
            copy(src, view, "TuneHeight", "TuneHeight");
        } else return null;
        view.putString("id", type);
        return view;
    }

    private static void copy(CompoundTag src, CompoundTag dst, String key, String out) {
        Tag tag = src.get(key);
        if (tag != null) dst.put(out, tag.copy());
    }
}
