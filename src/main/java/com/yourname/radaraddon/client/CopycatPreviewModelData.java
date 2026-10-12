package com.yourname.radaraddon.client;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.client.model.data.ModelProperty;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * Soft-compat：Copycats+ {@code getQuads} 读 {@code MATERIALS_PROPERTY}。
 * <p>
 * 单状态（half_panel / slice / slope…）键为 {@code "material"}；
 * 多状态（byte / byte_panel / slab…）键为各部件名（如 {@code top_northeast}）。
 * 若 Map 非空但缺部件键，Copycats 会<strong>整段跳过</strong>装配。
 */
public final class CopycatPreviewModelData {

    private static final ModelProperty<BlockState> CREATE_MATERIAL;
    private static final ModelProperty<BlockState> COPYCATS_MATERIAL;
    private static final ModelProperty<Map<String, BlockState>> COPYCATS_MATERIALS;
    private static final String MATERIAL_KEY;
    private static final Class<?> MULTI_STATE_IFACE;
    private static final Method STORAGE_PROPERTIES;
    private static final Method PART_EXISTS;

    static {
        CREATE_MATERIAL = firstProp(
                "MATERIAL_PROPERTY",
                "com.simibubi.create.content.decoration.copycat.CopycatModel",
                "com.simibubi.create.content.contraptions.components.copycat.CopycatModel");
        COPYCATS_MATERIAL = firstProp(
                "MATERIAL_PROPERTY",
                "com.copycatsplus.copycats.foundation.copycat.model.forge.CopycatModelForge",
                "com.copycatsplus.copycats.foundation.copycat.model.CopycatModel");
        COPYCATS_MATERIALS = firstProp(
                "MATERIALS_PROPERTY",
                "com.copycatsplus.copycats.foundation.copycat.model.forge.CopycatModelForge",
                "com.copycatsplus.copycats.foundation.copycat.model.CopycatModel");
        String key = "material";
        try {
            Field f = Class.forName(
                            "com.copycatsplus.copycats.foundation.copycat.model.CopycatModelCore")
                    .getField("MATERIAL_KEY");
            Object v = f.get(null);
            if (v instanceof String s && !s.isEmpty()) key = s;
        } catch (Throwable ignored) {
        }
        MATERIAL_KEY = key;

        Class<?> multi = null;
        Method storage = null;
        Method exists = null;
        try {
            multi = Class.forName(
                    "com.copycatsplus.copycats.foundation.copycat.multistate.IMultiStateCopycatBlock");
            storage = multi.getMethod("storageProperties");
            exists = multi.getMethod("partExists", BlockState.class, String.class);
        } catch (Throwable ignored) {
        }
        MULTI_STATE_IFACE = multi;
        STORAGE_PROPERTIES = storage;
        PART_EXISTS = exists;
    }

    private CopycatPreviewModelData() {}

    public static boolean isAvailable() {
        return CREATE_MATERIAL != null || COPYCATS_MATERIAL != null || COPYCATS_MATERIALS != null;
    }

    private static <T> ModelProperty<T> firstProp(String field, String... classNames) {
        for (String className : classNames) {
            ModelProperty<T> p = findProp(className, field);
            if (p != null) return p;
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private static <T> ModelProperty<T> findProp(String className, String field) {
        try {
            Class<?> c = Class.forName(className);
            Field f = c.getField(field);
            Object v = f.get(null);
            if (v instanceof ModelProperty<?> mp) {
                return (ModelProperty<T>) mp;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    /** 按 copycat 方块状态注入材质（自动展开多状态部件键）。 */
    public static ModelData forCopycat(BlockState copycatState, Map<String, BlockState> materials) {
        Map<String, BlockState> map = new HashMap<>();
        if (materials != null) {
            for (Map.Entry<String, BlockState> e : materials.entrySet()) {
                if (e.getKey() == null || e.getKey().isEmpty()) continue;
                BlockState st = e.getValue();
                if (st == null || st.isAir()) continue;
                map.put(e.getKey(), st);
            }
        }
        BlockState primary = primaryOf(map);
        if (primary == null) {
            // 无材质时仍渲染外形（石质兜底），避免整块消失
            primary = Blocks.STONE.defaultBlockState();
        }
        map.putIfAbsent(MATERIAL_KEY, primary);
        expandMultiStateKeys(copycatState, map, primary);
        expandBooleanPropertyKeys(copycatState, map, primary);
        return build(map, primary);
    }

    public static ModelData ofMaterial(BlockState material) {
        return forCopycat(null, material == null ? null : Map.of(MATERIAL_KEY, material));
    }

    public static ModelData ofMaterials(Map<String, BlockState> materials) {
        return forCopycat(null, materials);
    }

    private static BlockState primaryOf(Map<String, BlockState> map) {
        if (map.containsKey(MATERIAL_KEY)) {
            BlockState st = map.get(MATERIAL_KEY);
            if (st != null && !st.isAir()) return st;
        }
        for (BlockState st : map.values()) {
            if (st != null && !st.isAir()) return st;
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private static void expandMultiStateKeys(BlockState copycatState, Map<String, BlockState> map,
                                             BlockState primary) {
        if (copycatState == null || primary == null || MULTI_STATE_IFACE == null
                || STORAGE_PROPERTIES == null) {
            return;
        }
        Block block = copycatState.getBlock();
        if (!MULTI_STATE_IFACE.isInstance(block)) return;
        try {
            Object raw = STORAGE_PROPERTIES.invoke(block);
            if (!(raw instanceof Set<?> keys)) return;
            for (Object k : keys) {
                if (!(k instanceof String key) || key.isEmpty()) continue;
                if (PART_EXISTS != null) {
                    try {
                        Object ex = PART_EXISTS.invoke(block, copycatState, key);
                        if (ex instanceof Boolean b && !b) continue;
                    } catch (Throwable ignored) {
                    }
                }
                map.putIfAbsent(key, primary);
            }
        } catch (Throwable ignored) {
        }
    }

    /** 兜底：把为 true 的 BooleanProperty 名也填上材质（byte 等）。 */
    private static void expandBooleanPropertyKeys(BlockState copycatState, Map<String, BlockState> map,
                                                  BlockState primary) {
        if (copycatState == null || primary == null) return;
        for (Property<?> prop : copycatState.getProperties()) {
            if (!(prop instanceof BooleanProperty bp)) continue;
            if (!Boolean.TRUE.equals(copycatState.getValue(bp))) continue;
            String name = bp.getName();
            if (name != null && !name.isEmpty()) {
                map.putIfAbsent(name, primary);
            }
        }
    }

    private static ModelData build(Map<String, BlockState> materials, BlockState primary) {
        ModelData.Builder b = ModelData.builder();
        boolean any = false;
        if (COPYCATS_MATERIALS != null) {
            b.with(COPYCATS_MATERIALS, Collections.unmodifiableMap(new HashMap<>(materials)));
            any = true;
        }
        if (primary != null) {
            if (CREATE_MATERIAL != null) {
                b.with(CREATE_MATERIAL, primary);
                any = true;
            }
            if (COPYCATS_MATERIAL != null) {
                b.with(COPYCATS_MATERIAL, primary);
                any = true;
            }
        }
        return any ? b.build() : ModelData.EMPTY;
    }
}
