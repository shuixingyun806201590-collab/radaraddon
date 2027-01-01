package com.yourname.radaraddon.blueprint;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.Locale;

/**
 * 保险冻结：深拷贝蓝图后剥掉容器/弹库/流体可堆叠内容，保留结构与控制 NBT。
 * <p>
 * 付费复制（保险理赔、设计局下单、蓝图导入）都经这里。除了按键名剥，任何形如 ItemStack 的复合标签（{@code id} 字符串 +
 * {@code Count} 数字，单个或在列表里，任意深度）一律剥掉（MS-1，玩家 10-27 反馈：机械臂 {@code HeldItem} 不在键名单里，
 * 入库存下手持物品，再花钱放出的副本里机械臂还拿着它，可无限刷）。同类：置物台/机械手 {@code HeldItem}、{@code OutputBuffer}、
 * 溜槽 {@code Item}、讲台 {@code Book}、唱片机 {@code RecordItem}。只保留不消耗物品的幽灵配置：Create 过滤槽 {@code Filter}（槽里是真过滤器物品
 * 时也剥）与无线红石频率。
 * <p>
 * 例外（11-06 玩家反馈：付费副本里的伪装方块全变成没伪装的空壳）：伪装方块消耗的方块 {@code Item} 与旁边 {@code Material} 是同一方块时
 * 保留（改成 1 个、去掉物品 NBT）。Create {@code CopycatBlockEntity.read} 拿空 Item 校验材质，{@code getAcceptedBlockState} 返回 null，
 * 外观就被重置成空壳，所以只留 {@code Material} 不够。这块是船体结构的一部分（拆掉掉出 1 个材质，与拆普通船体方块同理），
 * 设计局/导入按每块伪装材质计费（{@code BlueprintImportScan.addBlock}）。
 */
public final class BlueprintInventoryStrip {

    private BlueprintInventoryStrip() {}

    public static AircraftBlueprint freezeEmpty(AircraftBlueprint src) {
        if (src == null) return null;
        AircraftBlueprint copy = AircraftBlueprint.load(src.save());
        if (copy == null) return null;
        stripInPlace(copy);
        return copy;
    }

    public static void stripInPlace(AircraftBlueprint bp) {
        if (bp == null) return;
        for (int i = 0; i < bp.blocks.size(); i++) {
            AircraftBlueprint.BlockEntry e = bp.blocks.get(i);
            if (e == null) continue;
            bp.blocks.set(i, new AircraftBlueprint.BlockEntry(
                    e.x(), e.y(), e.z(), e.state(), stripBlockTag(e.beTag())));
        }
        if (bp.companions != null) {
            for (BlueprintControlCraft.CompanionPart part : bp.companions) {
                if (part == null || part.blocks == null) continue;
                for (int i = 0; i < part.blocks.size(); i++) {
                    AircraftBlueprint.BlockEntry e = part.blocks.get(i);
                    if (e == null) continue;
                    part.blocks.set(i, new AircraftBlueprint.BlockEntry(
                            e.x(), e.y(), e.z(), e.state(), stripBlockTag(e.beTag())));
                }
            }
        }
        if (bp.entities != null) {
            for (int i = 0; i < bp.entities.size(); i++) {
                BlueprintShipEntities.EntityEntry e = bp.entities.get(i);
                if (e == null || e.nbt() == null) continue;
                CompoundTag nbt = e.nbt().copy();
                stripTag(nbt, true);
                bp.entities.set(i, new BlueprintShipEntities.EntityEntry(e.relX(), e.relY(), e.relZ(), nbt));
            }
        }
    }

    /** 测试/调用方已拿到 BE 标签时用：剥库存键和弹药区共享键。 */
    public static CompoundTag strippedCopy(CompoundTag tag) {
        return stripBlockTag(tag);
    }

    private static CompoundTag stripBlockTag(CompoundTag tag) {
        if (tag == null || tag.isEmpty()) return tag;
        CompoundTag out = tag.copy();
        stripTag(out, false);
        return out;
    }

    private static void stripTag(CompoundTag tag, boolean entity) {
        if (tag == null) return;
        for (String key : new ArrayList<>(tag.getAllKeys())) {
            if (isLootKey(key, entity)) {
                tag.remove(key);
                continue;
            }
            byte type = tag.getTagType(key);
            if ((type == Tag.TAG_COMPOUND || type == Tag.TAG_LIST) && isItemWrapperKey(key)) {
                tag.remove(key);
                continue;
            }
            if (type == Tag.TAG_COMPOUND) {
                CompoundTag sub = tag.getCompound(key);
                if (isItemHandler(sub)) {
                    tag.remove(key);
                    continue;
                }
                if (isItemStack(sub)) {
                    if (!entity && isCopycatFace(tag, key, sub)) tag.put(key, oneBlock(sub));
                    else if (!isGhostConfig(key, sub)) tag.remove(key);
                    continue;
                }
                stripTag(sub, entity);
            } else if (type == Tag.TAG_LIST) {
                ListTag list = tag.getList(key, Tag.TAG_COMPOUND);
                for (int i = list.size() - 1; i >= 0; i--) {
                    CompoundTag e = list.getCompound(i);
                    if (isItemStack(e)) list.remove(i);
                    else stripTag(e, entity);
                }
            }
        }
    }

    /**
     * MS-1: holders dropped whole (only as a compound or list, never a plain flag of the same name): the Create arm / deployer /
     * depot / drain hand (a depot's HeldItem is a transported stack wrapped round the item), depot buffers, deployer overflow,
     * lectern book, jukebox record, magazine hoist. Read back absent, they hold nothing.
     */
    static boolean isItemWrapperKey(String key) {
        String k = key == null ? "" : key.toLowerCase(Locale.ROOT);
        return k.equals("helditem") || k.equals("outputbuffer") || k.equals("incomingitems") || k.equals("overflow")
                || k.equals("book") || k.equals("recorditem") || k.equals("hoisted");
    }

    /** Serialized ItemStack ({@code ItemStack.save}): an {@code id} string and a numeric {@code Count}, empty or not. */
    static boolean isItemStack(CompoundTag sub) {
        return sub != null && sub.contains("id", Tag.TAG_STRING) && sub.contains("Count", Tag.TAG_ANY_NUMERIC);
    }

    /**
     * A stack that only configures the block and never consumed an item: Create's filter slot (a ghost copy; but a real
     * filter item put in it is consumed, so that is stripped) and redstone-link frequencies.
     */
    static boolean isGhostConfig(String key, CompoundTag stack) {
        String k = key == null ? "" : key.toLowerCase(Locale.ROOT);
        if (k.equals("frequencyfirst") || k.equals("frequencylast")) return true;
        if (!k.equals("filter")) return false;
        String id = stack.getString("id").toLowerCase(Locale.ROOT);
        return !(id.startsWith("create:") && id.endsWith("filter"));
    }

    /**
     * A copycat's consumed block (Create {@code Item} beside {@code Material}; Copycats+ parts the same under their own compound): the
     * stack's item is the very block its sibling {@code Material} / {@code material} block state names. Any other stack is stripped.
     */
    static boolean isCopycatFace(CompoundTag holder, String key, CompoundTag stack) {
        String k = key == null ? "" : key.toLowerCase(Locale.ROOT);
        if (!k.equals("item") && !k.equals("consumeditem") && !k.equals("consumed_item")) return false;
        String id = stack.getString("id");
        if (id.isEmpty()) return false;
        return id.equals(materialName(holder));
    }

    /** The block id of the copycat material beside the consumed stack ({@code Material}: a block state; or a plain id string), "" if none. */
    static String materialName(CompoundTag holder) {
        if (holder == null) return "";
        for (String mk : new String[]{"Material", "material"}) {
            if (holder.contains(mk, Tag.TAG_COMPOUND)) {
                String n = holder.getCompound(mk).getString("Name");
                if (!n.isEmpty()) return n;
            }
            if (holder.contains(mk, Tag.TAG_STRING) && !holder.getString(mk).isEmpty()) return holder.getString(mk);
        }
        return "";
    }

    /** One of the block, no item NBT (what Create's own writeSafe keeps). */
    private static CompoundTag oneBlock(CompoundTag stack) {
        CompoundTag one = new CompoundTag();
        one.putString("id", stack.getString("id"));
        one.putByte("Count", (byte) 1);
        return one;
    }

    /**
     * Copycat faces left in a stripped BE tag, any depth (a multi-part copycat has one per part): their block ids, for the bill.
     */
    public static java.util.List<String> copycatFaces(CompoundTag tag) {
        java.util.List<String> out = new ArrayList<>();
        collectFaces(tag, out, 0);
        return out;
    }

    private static void collectFaces(CompoundTag tag, java.util.List<String> out, int depth) {
        if (tag == null || depth > 8) return;
        for (String key : tag.getAllKeys()) {
            if (tag.getTagType(key) != Tag.TAG_COMPOUND) continue;
            CompoundTag sub = tag.getCompound(key);
            if (isItemStack(sub)) {
                if (isCopycatFace(tag, key, sub)) out.add(sub.getString("id"));
            } else {
                collectFaces(sub, out, depth + 1);
            }
        }
    }

    /**
     * Forge {@code ItemStackHandler.serializeNBT} 的形状：同时有 {@code Items} 列表和 {@code Size} 整数。
     * 不靠键名，本模组的 {@code inv}、将来新加的手柄都能剥掉。
     */
    static boolean isItemHandler(CompoundTag sub) {
        return sub != null && sub.contains("Items", Tag.TAG_LIST) && sub.contains("Size", Tag.TAG_INT);
    }

    private static boolean isLootKey(String key, boolean entity) {
        if (key == null || key.isEmpty()) return false;
        String k = key.toLowerCase(Locale.ROOT);
        if (k.equals("items") || k.equals("inv") || k.equals("inventory") || k.equals("iteminventory")
                || k.equals("inventoryitems") || k.equals("itemhandler")
                || k.equals("inputinventory") || k.equals("outputinventory")
                || k.equals("inputitems") || k.equals("outputitems")
                || k.equals("handitems") || k.equals("armoritems")
                || k.equals("tanks") || k.equals("tank") || k.equals("fluids")
                || k.equals("fluidinventory") || k.equals("tankcontent")
                || k.equals("inputtank") || k.equals("outputtank")
                || k.equals("fluidtank") || k.equals("content")
                || k.equals("feedreserverounds") || k.equals("feedreservetype")
                || k.equals("ammo") || k.equals("munitions") || k.equals("shells")
                || k.equals("magazine") || k.equals("projectiles")
                || k.equals("zoneid") || k.equals("zone")) {
            return true;
        }
        if (k.equals("fluid") || k.equals("fluids")) return true;
        // 实体可剥 Item；方块 BE 的 Item 常是 Copycat 伪装，保留
        return entity && k.equals("item");
    }
}
