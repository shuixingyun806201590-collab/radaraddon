package com.yourname.radaraddon.blueprint;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.lang.reflect.Method;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Create / Copycats+ 伪装材质：入库时盖上 {@code previewMaterial}，
 * 3D 网格也能从原版 Material NBT 回读（旧蓝图不必重新入库也能上色）。
 */
public final class CopycatMaterialNbt {

    private CopycatMaterialNbt() {}

    public static CompoundTag stamp(CompoundTag tag, BlockEntity be) {
        if (tag == null) return tag;
        Map<String, BlockState> mats = new LinkedHashMap<>();
        harvestLive(be, mats);
        harvestNbt(tag, mats);
        if (mats.isEmpty()) return tag;
        BlockState primary = primaryOf(mats);
        if (primary != null && !primary.isAir()) {
            ResourceLocation id = BuiltInRegistries.BLOCK.getKey(primary.getBlock());
            if (id != null) tag.putString("previewMaterial", id.toString());
        }
        CompoundTag multi = new CompoundTag();
        for (Map.Entry<String, BlockState> e : mats.entrySet()) {
            if (e.getKey() == null || e.getValue() == null || e.getValue().isAir()) continue;
            ResourceLocation id = BuiltInRegistries.BLOCK.getKey(e.getValue().getBlock());
            if (id != null) multi.putString(e.getKey(), id.toString());
        }
        if (!multi.isEmpty()) tag.put("previewMaterials", multi);
        return tag;
    }

    public static Map<String, BlockState> parse(CompoundTag tag) {
        Map<String, BlockState> out = new LinkedHashMap<>();
        if (tag == null || tag.isEmpty()) return out;
        harvestNbt(tag, out);
        return out;
    }

    public static BlockState primaryOf(Map<String, BlockState> mats) {
        if (mats == null || mats.isEmpty()) return null;
        BlockState named = mats.get("material");
        if (named != null && !named.isAir() && !isCopycatShell(named)) return named;
        for (BlockState st : mats.values()) {
            if (st != null && !st.isAir() && !isCopycatShell(st)) return st;
        }
        for (BlockState st : mats.values()) {
            if (st != null && !st.isAir()) return st;
        }
        return null;
    }

    private static void harvestLive(BlockEntity be, Map<String, BlockState> out) {
        if (be == null) return;
        for (Method m : be.getClass().getMethods()) {
            if (m.getParameterCount() != 0) continue;
            String n = m.getName();
            if (n.contains("Storage") && (n.contains("Material") || n.contains("Copycat"))) {
                harvestStorage(be, n, out);
            }
        }
        harvestStorage(be, "getMaterialItemStorage", out);
        try {
            Method m = findMethod(be.getClass(), "getMaterial");
            if (m != null) {
                BlockState st = materialOf(m.invoke(be));
                if (st != null) out.putIfAbsent("material", st);
            }
        } catch (Throwable ignored) {}
        try {
            Method m = findMethod(be.getClass(), "getConsumedItem");
            if (m != null) {
                BlockState st = materialOf(m.invoke(be));
                if (st != null) out.putIfAbsent("material", st);
            }
        } catch (Throwable ignored) {}
    }

    private static void harvestStorage(BlockEntity be, String method, Map<String, BlockState> out) {
        try {
            Method storage = findMethod(be.getClass(), method);
            if (storage == null) return;
            Object bag = storage.invoke(be);
            if (bag == null) return;
            Method all = findMethod(bag.getClass(), "getAllMaterials");
            if (all != null) {
                Object raw = all.invoke(bag);
                int i = 0;
                if (raw instanceof Collection<?> c) {
                    for (Object o : c) {
                        BlockState st = materialOf(o);
                        if (st != null) out.putIfAbsent("part" + i++, st);
                    }
                } else if (raw instanceof Map<?, ?> m) {
                    for (Map.Entry<?, ?> e : m.entrySet()) {
                        BlockState st = materialOf(e.getValue());
                        if (st != null && e.getKey() != null) {
                            out.putIfAbsent(String.valueOf(e.getKey()), st);
                        }
                    }
                }
            }
            Method map = findMethod(bag.getClass(), "getMaterialMap");
            if (map == null) map = findMethod(bag.getClass(), "getMaterials");
            if (map != null) {
                Object raw = map.invoke(bag);
                if (raw instanceof Map<?, ?> m) {
                    for (Map.Entry<?, ?> e : m.entrySet()) {
                        BlockState st = materialOf(e.getValue());
                        if (st != null && e.getKey() != null) {
                            out.putIfAbsent(String.valueOf(e.getKey()), st);
                        }
                    }
                }
            }
            Method props = findMethod(bag.getClass(), "getAllProperties");
            Method getItem = findInvoke1(bag.getClass(), "getMaterialItem");
            if (props != null && getItem != null) {
                Object keys = props.invoke(bag);
                if (keys instanceof Iterable<?> it) {
                    for (Object k : it) {
                        if (k == null) continue;
                        BlockState st = materialOf(getItem.invoke(bag, k));
                        if (st != null) out.putIfAbsent(String.valueOf(k), st);
                    }
                }
            }
        } catch (Throwable ignored) {}
    }

    private static void harvestNbt(CompoundTag tag, Map<String, BlockState> out) {
        if (tag.contains("previewMaterials", Tag.TAG_COMPOUND)) {
            CompoundTag multi = tag.getCompound("previewMaterials");
            for (String key : multi.getAllKeys()) {
                BlockState st = fromId(multi.getString(key));
                if (st != null) out.putIfAbsent(key, st);
            }
        }
        if (tag.contains("previewMaterial", Tag.TAG_STRING)) {
            BlockState st = fromId(tag.getString("previewMaterial"));
            if (st != null) out.putIfAbsent("material", st);
        }
        putState(out, "material", tag.get("Material"));
        putState(out, "material", tag.get("material"));
        putState(out, "material", tag.get("Item"));
        putState(out, "material", tag.get("item"));
        putState(out, "material", tag.get("ConsumedItem"));
        harvestPartBag(tag.getCompound("material_data"), out);
        harvestPartBag(tag.getCompound("MaterialItemStorage"), out);
        harvestPartBag(tag.getCompound("materialItemStorage"), out);
        harvestPartBag(tag.getCompound("materials"), out);
        if (tag.contains("Materials", Tag.TAG_COMPOUND)) {
            harvestPartBag(tag.getCompound("Materials"), out);
        }
        if (tag.contains("Materials", Tag.TAG_LIST)) {
            ListTag list = tag.getList("Materials", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                putState(out, "part" + i, list.getCompound(i));
            }
        }
    }

    /** Copycats+：`material_data.{part}.material` / `Materials.{part}` 物品堆。 */
    private static void harvestPartBag(CompoundTag bag, Map<String, BlockState> out) {
        if (bag == null || bag.isEmpty()) return;
        for (String key : bag.getAllKeys()) {
            Tag raw = bag.get(key);
            putState(out, key, raw);
            if (raw instanceof CompoundTag part) {
                putState(out, key, part.get("material"));
                putState(out, key, part.get("Material"));
                putState(out, key, part.get("Block"));
                putState(out, key, part.get("BlockState"));
                putState(out, key, part.get("Item"));
                putState(out, key, part.get("item"));
                putState(out, key, part.get("ConsumedItem"));
            }
        }
    }

    private static void putState(Map<String, BlockState> out, String key, Tag raw) {
        BlockState st = asState(raw);
        if (st != null && key != null && !key.isEmpty()) out.putIfAbsent(key, st);
    }

    private static BlockState asState(Object o) {
        if (o == null) return null;
        if (o instanceof BlockState st) return st.isAir() ? null : st;
        if (o instanceof Block b) {
            BlockState st = b.defaultBlockState();
            return st.isAir() ? null : st;
        }
        if (o instanceof ItemStack stack && !stack.isEmpty()) return asState(stack.getItem());
        if (o instanceof Item item) {
            Block b = Block.byItem(item);
            if (b != null && b != Blocks.AIR) {
                BlockState st = b.defaultBlockState();
                return st.isAir() ? null : st;
            }
            return null;
        }
        if (o instanceof Tag t) return fromTag(t);
        return null;
    }

    private static BlockState materialOf(Object o) {
        BlockState direct = asState(o);
        if (direct != null) return direct;
        BlockState via = invokeState(o, "getMaterial", "material", "getBlockState", "getState");
        if (via != null) return via;
        try {
            Method m = findMethod(o.getClass(), "getConsumedItem");
            if (m == null) m = findMethod(o.getClass(), "getItem");
            if (m != null) return asState(m.invoke(o));
        } catch (Throwable ignored) {}
        return null;
    }

    private static BlockState invokeState(Object o, String... names) {
        if (o == null) return null;
        for (String name : names) {
            try {
                Method m = findMethod(o.getClass(), name);
                if (m != null) {
                    BlockState st = asState(m.invoke(o));
                    if (st != null) return st;
                }
            } catch (Throwable ignored) {}
        }
        return null;
    }

    private static Method findInvoke1(Class<?> clz, String name) {
        for (Class<?> c = clz; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Method m : c.getMethods()) {
                if (name.equals(m.getName()) && m.getParameterCount() == 1) {
                    m.setAccessible(true);
                    return m;
                }
            }
            for (Method m : c.getDeclaredMethods()) {
                if (name.equals(m.getName()) && m.getParameterCount() == 1) {
                    m.setAccessible(true);
                    return m;
                }
            }
        }
        return null;
    }

    private static BlockState fromTag(Tag raw) {
        if (raw == null) return null;
        if (raw.getId() == Tag.TAG_STRING) {
            return fromId(raw.getAsString());
        }
        if (!(raw instanceof CompoundTag ct) || ct.isEmpty()) return null;
        if (ct.contains("Name", Tag.TAG_STRING) || ct.contains("Name", Tag.TAG_STRING)) {
            try {
                BlockState st = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), ct);
                if (st != null && !st.isAir()) return st;
            } catch (Throwable ignored) {}
        }
        if (ct.contains("id", Tag.TAG_STRING)) {
            BlockState fromItem = fromItemId(ct.getString("id"));
            if (fromItem != null) return fromItem;
            BlockState fromBlock = fromId(ct.getString("id"));
            if (fromBlock != null) return fromBlock;
        }
        if (ct.contains("Item", Tag.TAG_COMPOUND)) return fromTag(ct.get("Item"));
        if (ct.contains("item", Tag.TAG_COMPOUND)) return fromTag(ct.get("item"));
        if (ct.contains("BlockState", Tag.TAG_COMPOUND)) return fromTag(ct.get("BlockState"));
        if (ct.contains("material", Tag.TAG_COMPOUND) || ct.contains("Material", Tag.TAG_COMPOUND)) {
            Tag inner = ct.contains("Material", Tag.TAG_COMPOUND) ? ct.get("Material") : ct.get("material");
            return fromTag(inner);
        }
        if (ct.contains("material", Tag.TAG_STRING)) return fromId(ct.getString("material"));
        return null;
    }

    private static BlockState fromItemId(String id) {
        ResourceLocation rl = parseId(id);
        if (rl == null) return null;
        Item item = BuiltInRegistries.ITEM.get(rl);
        if (item == null || item == Items.AIR) return null;
        Block b = Block.byItem(item);
        if (b == null || b == Blocks.AIR) return null;
        BlockState st = b.defaultBlockState();
        return st.isAir() ? null : st;
    }

    private static BlockState fromId(String id) {
        ResourceLocation rl = parseId(id);
        if (rl == null) return null;
        Block b = BuiltInRegistries.BLOCK.get(rl);
        if (b == null || b == Blocks.AIR) return null;
        BlockState st = b.defaultBlockState();
        return st.isAir() ? null : st;
    }

    private static ResourceLocation parseId(String raw) {
        if (raw == null || raw.isBlank()) return null;
        return ResourceLocation.tryParse(raw.trim());
    }

    private static boolean isCopycatShell(BlockState st) {
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(st.getBlock());
        if (id == null) return false;
        String p = id.getPath();
        return p.contains("copycat_base") || p.equals("copycat");
    }

    private static Method findMethod(Class<?> clz, String name) {
        for (Class<?> c = clz; c != null && c != Object.class; c = c.getSuperclass()) {
            try {
                Method m = c.getMethod(name);
                m.setAccessible(true);
                return m;
            } catch (NoSuchMethodException ignored) {}
            try {
                Method m = c.getDeclaredMethod(name);
                m.setAccessible(true);
                return m;
            } catch (NoSuchMethodException ignored) {}
        }
        return null;
    }
}
