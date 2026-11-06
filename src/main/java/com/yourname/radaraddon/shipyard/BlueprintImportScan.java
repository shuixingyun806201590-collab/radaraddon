package com.yourname.radaraddon.shipyard;

import com.yourname.radaraddon.blueprint.AircraftBlueprint;
import com.yourname.radaraddon.blueprint.BlueprintControlCraft;
import com.yourname.radaraddon.blueprint.BlueprintInventoryStrip;
import com.yourname.radaraddon.blueprint.BlueprintShipEntities;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.fml.ModList;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 上传蓝图严格审查：剥物品、禁 OP/创造/命令木马、禁维度仓一类远程仓储。
 * 机械动力 / Copycats / CBC / 柴油机 / 控制学等船体部件按服务端已装模组放行；
 * NBT 里的方块实体 id（如 create:copycat、create:simple_kinetic）不是未登记方块。
 */
public final class BlueprintImportScan {

    public static final int MAX_REASONS = 16;

    private BlueprintImportScan() {}

    public static final class Result {
        public final boolean passed;
        public final List<String> reasons;
        /** block/item id → count（已剥容器后的结构） */
        public final Map<ResourceLocation, Integer> billable;

        Result(boolean passed, List<String> reasons, Map<ResourceLocation, Integer> billable) {
            this.passed = passed;
            this.reasons = List.copyOf(reasons);
            this.billable = Map.copyOf(billable);
        }
    }

    public static Result inspect(AircraftBlueprint src) {
        List<String> reasons = new ArrayList<>();
        if (src == null || src.blocks == null || src.blocks.isEmpty()) {
            return new Result(false, List.of("空蓝图"), Map.of());
        }
        AircraftBlueprint bp = AircraftBlueprint.load(src.save());
        if (bp == null) {
            return new Result(false, List.of("蓝图无法解析"), Map.of());
        }
        BlueprintInventoryStrip.stripInPlace(bp);
        stripImportExtras(bp);

        Map<ResourceLocation, Integer> voxels = new LinkedHashMap<>();
        collectVoxelBlocks(bp, voxels, reasons);
        scanAllNbt(bp, voxels, reasons);

        if (bp.taovShipData != null) {
            bp.taovShipData = new CompoundTag();
        }

        if (reasons.size() > MAX_REASONS) {
            int extra = reasons.size() - MAX_REASONS;
            reasons = new ArrayList<>(reasons.subList(0, MAX_REASONS));
            reasons.add("另有 " + extra + " 条违规未列出");
        }
        boolean ok = reasons.isEmpty() && !voxels.isEmpty();
        if (voxels.isEmpty() && reasons.isEmpty()) {
            reasons.add("剥离后无有效结构方块");
            ok = false;
        }
        return new Result(ok, reasons, voxels);
    }

    /** 审查通过后的干净蓝图（剥物品、清港口归属）。 */
    public static AircraftBlueprint sanitize(AircraftBlueprint src) {
        if (src == null) return null;
        AircraftBlueprint bp = AircraftBlueprint.load(src.save());
        if (bp == null) return null;
        BlueprintInventoryStrip.stripInPlace(bp);
        stripImportExtras(bp);
        bp.taovShipData = null;
        return bp;
    }

    private static void collectVoxelBlocks(AircraftBlueprint bp, Map<ResourceLocation, Integer> voxels,
                                          List<String> reasons) {
        for (AircraftBlueprint.BlockEntry e : bp.blocks) {
            addBlock(e, voxels, reasons);
        }
        if (bp.companions != null) {
            for (BlueprintControlCraft.CompanionPart part : bp.companions) {
                if (part == null || part.blocks == null) continue;
                for (AircraftBlueprint.BlockEntry e : part.blocks) {
                    addBlock(e, voxels, reasons);
                }
            }
        }
    }

    private static void addBlock(AircraftBlueprint.BlockEntry e, Map<ResourceLocation, Integer> voxels,
                                 List<String> reasons) {
        if (e == null || e.state() == null || e.state().isAir()) return;
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(e.state().getBlock());
        if (id == null) {
            addReason(reasons, "未知方块");
            return;
        }
        String hit = forbiddenReason(id, false);
        if (hit != null) {
            addReason(reasons, hit);
            return;
        }
        if (e.beTag() != null) {
            // 11-06: a copycat's consumed block now stays in the copy (else Create resets its look); breaking it gives that block
            // back, so every copycat pays for its material like a hull block (before scanTag, whose considerId adds a new id once)
            for (String face : BlueprintInventoryStrip.copycatFaces(e.beTag())) {
                ResourceLocation fid = ResourceLocation.tryParse(face);
                if (fid != null && !skipBill(fid) && BuiltInRegistries.BLOCK.containsKey(fid)
                        && BuiltInRegistries.BLOCK.get(fid) != Blocks.AIR) voxels.merge(fid, 1, Integer::sum);
            }
            scanTag(e.beTag(), false, id, voxels, reasons, new LinkedHashSet<>());
        }
        if (skipBill(id)) return;
        voxels.merge(id, 1, Integer::sum);
    }

    private static void scanAllNbt(AircraftBlueprint bp, Map<ResourceLocation, Integer> voxels,
                                   List<String> reasons) {
        if (bp.entities != null) {
            for (BlueprintShipEntities.EntityEntry ent : bp.entities) {
                if (ent == null || ent.nbt() == null) continue;
                CompoundTag nbt = ent.nbt();
                String eid = nbt.getString("id");
                String er = forbiddenEntity(eid);
                if (er != null) addReason(reasons, er);
                scanTag(nbt, true, null, voxels, reasons, new LinkedHashSet<>());
            }
        }
        if (bp.wireNetwork != null) {
            scanTag(bp.wireNetwork, false, null, voxels, reasons, new LinkedHashSet<>());
        }
    }

    private static void scanTag(CompoundTag tag, boolean entity, ResourceLocation hostBlock,
                                Map<ResourceLocation, Integer> voxels, List<String> reasons,
                                Set<CompoundTag> seen) {
        if (tag == null || tag.isEmpty() || !seen.add(tag)) return;
        for (String key : tag.getAllKeys()) {
            String lk = key.toLowerCase(Locale.ROOT);
            if (isForbiddenNbtKey(lk)) {
                addReason(reasons, "木马 NBT「" + key + "」");
                continue;
            }
            if (isLeftoverLootKey(lk, entity, hostBlock)) {
                if (nonEmptyLoot(tag, key)) {
                    addReason(reasons, "残留物品数据「" + key + "」");
                }
                continue;
            }
            byte type = tag.getTagType(key);
            if (type == Tag.TAG_STRING) {
                String val = tag.getString(key);
                if ("pages".equals(lk) || "page".equals(lk) || "text".equals(lk) || "command".equals(lk)) {
                    if (looksLikeCommandPayload(val)) {
                        addReason(reasons, "命令/点击事件文本");
                    }
                }
                if ("id".equals(lk) || "name".equals(lk) || "block".equals(lk) || "item".equals(lk)
                        || "material".equals(lk)) {
                    considerId(val, voxels, reasons, hostBlock);
                }
            } else if (type == Tag.TAG_COMPOUND) {
                scanTag(tag.getCompound(key), entity, hostBlock, voxels, reasons, seen);
            } else if (type == Tag.TAG_LIST) {
                if (looksLikeItemList(lk) && !tag.getList(key, Tag.TAG_COMPOUND).isEmpty()) {
                    addReason(reasons, "残留物品栏「" + key + "」");
                    continue;
                }
                ListTag list = tag.getList(key, Tag.TAG_COMPOUND);
                for (int i = 0; i < list.size(); i++) {
                    scanTag(list.getCompound(i), entity, hostBlock, voxels, reasons, seen);
                }
                if ("pages".equals(lk)) {
                    ListTag strPages = tag.getList(key, Tag.TAG_STRING);
                    for (int i = 0; i < strPages.size(); i++) {
                        if (looksLikeCommandPayload(strPages.getString(i))) {
                            addReason(reasons, "书页命令/点击事件");
                            break;
                        }
                    }
                }
            }
        }
    }

    private static void considerId(String raw, Map<ResourceLocation, Integer> voxels,
                                   List<String> reasons, ResourceLocation hostBlock) {
        if (raw == null || raw.indexOf(':') < 0) return;
        ResourceLocation id = ResourceLocation.tryParse(raw.trim().toLowerCase(Locale.ROOT));
        if (id == null) return;
        if ("minecraft".equals(id.getNamespace()) && isVanillaMeta(id.getPath())) return;
        String hit = forbiddenReason(id, true);
        if (hit != null) {
            addReason(reasons, hit);
            return;
        }
        if (bannedNamespace(id.getNamespace())) {
            addReason(reasons, "禁止模组 " + id);
            return;
        }
        boolean isBlock = BuiltInRegistries.BLOCK.containsKey(id)
                && BuiltInRegistries.BLOCK.get(id) != Blocks.AIR;
        boolean isItem = BuiltInRegistries.ITEM.containsKey(id)
                && BuiltInRegistries.ITEM.get(id) != Items.AIR;
        if (!isBlock && !isItem) {
            // Create Copycat / 传动 BE、控制学、CBC 炮闩等写在 NBT id 里，不是方块注册名。
            if (BuiltInRegistries.BLOCK_ENTITY_TYPE.containsKey(id)
                    || BuiltInRegistries.ENTITY_TYPE.containsKey(id)
                    || BuiltInRegistries.FLUID.containsKey(id)
                    || namespaceAllowed(id.getNamespace())) {
                return;
            }
            addReason(reasons, "未安装模组 " + id);
            return;
        }
        if (isBlock && !skipBill(id) && !voxels.containsKey(id)
                && (hostBlock == null || !hostBlock.equals(id))) {
            // Contraption 里多出来的、体素表没有的方块：按出现计 1 次防漏（同 id 已在体素里则不重复加价）
            voxels.merge(id, 1, Integer::sum);
        }
    }

    private static boolean isVanillaMeta(String path) {
        return "overworld".equals(path) || "the_nether".equals(path) || "the_end".equals(path)
                || "air".equals(path) || path.startsWith("worldgen/") || path.contains("/");
    }

    public static String forbiddenReason(ResourceLocation id, boolean asMaybeItem) {
        if (id == null) return "空 id";
        String ns = id.getNamespace();
        String path = id.getPath();
        String full = id.toString();
        if (bannedNamespace(ns)) {
            return "禁止模组 " + full;
        }
        if (path.contains("creative") || path.contains("command_block") || path.endsWith("command_block")
                || path.contains("debug_stick") || path.contains("structure_block")
                || path.contains("jigsaw") || path.equals("barrier") || path.equals("light")
                || path.equals("structure_void") || path.equals("bedrock")
                || path.contains("spawn_egg") || path.equals("spawner") || path.equals("trial_spawner")
                || path.contains("end_portal") || path.equals("end_gateway")
                || path.equals("nether_portal") || path.equals("moving_piston")
                || path.equals("knowledge_book") || path.equals("bundle")
                || path.contains("handheld_worldshaper") || path.contains("worldshaper")
                || path.contains("gravitron")) {
            return "非法方块/物品 " + full;
        }
        if ("minecraft".equals(ns) && (path.equals("player_head") || path.equals("player_wall_head"))) {
            return "自定义头颅禁止上传 " + full;
        }
        if (path.contains("command_block_minecart")) return "命令方块矿车 " + full;
        return null;
    }

    /**
     * 维度仓 / 压缩空间 / 远程仓储：蓝图里带方块就能跨图复制库存，一律拒。
     * 机械动力创造电机等走 path 含 creative，不在这里按模组一刀切。
     */
    public static boolean bannedNamespace(String ns) {
        if (ns == null || ns.isEmpty()) return false;
        return "beyonddimensions".equals(ns)
                || "compactmachines".equals(ns)
                || "compactmachines3".equals(ns)
                || "rftoolsdim".equals(ns)
                || "rftoolsdimensions".equals(ns)
                || "dimstorage".equals(ns)
                || "dimensionalpockets".equals(ns)
                || "dimensionalpocketsii".equals(ns)
                || "entangled".equals(ns)
                || "entangle".equals(ns)
                || "tesseract".equals(ns)
                || "tesseracts".equals(ns)
                || "worldedit".equals(ns)
                || "worldeditcui".equals(ns);
    }

    private static boolean namespaceAllowed(String ns) {
        if (ns == null || ns.isEmpty()) return false;
        if (bannedNamespace(ns)) return false;
        if ("minecraft".equals(ns) || "forge".equals(ns) || "c".equals(ns) || "neoforge".equals(ns)) {
            return true;
        }
        return ModList.get().isLoaded(ns);
    }

    private static String forbiddenEntity(String id) {
        if (id == null || id.isBlank()) return null;
        String s = id.toLowerCase(Locale.ROOT);
        ResourceLocation rl = ResourceLocation.tryParse(s);
        if (rl != null && bannedNamespace(rl.getNamespace())) {
            return "禁止模组实体 " + id;
        }
        if (s.contains("command_block") || s.contains("creative") || s.contains("spawner")) {
            return "非法实体 " + id;
        }
        return null;
    }

    private static boolean isForbiddenNbtKey(String lk) {
        return "command".equals(lk) || "lastoutput".equals(lk);
    }

    private static boolean isLeftoverLootKey(String lk, boolean entity, ResourceLocation host) {
        if ("items".equals(lk) || "inventory".equals(lk) || "iteminventory".equals(lk)
                || "itemhandler".equals(lk) || "inputitems".equals(lk) || "outputitems".equals(lk)
                || "handitems".equals(lk) || "armoritems".equals(lk) || "ammo".equals(lk)
                || "munitions".equals(lk) || "shells".equals(lk) || "magazine".equals(lk)
                || "tanks".equals(lk) || "fluids".equals(lk) || "loottable".equals(lk)
                || "spawndata".equals(lk) || "spawnpotentials".equals(lk)
                || "contents".equals(lk) || "storeditems".equals(lk)
                || "chargedprojectiles".equals(lk) || "equipment".equals(lk)) {
            return true;
        }
        // 实体 Item 已剥；方块 Item 可能是 Copycat，留给 considerId
        return entity && "item".equals(lk);
    }

    private static boolean looksLikeItemList(String lk) {
        return "items".equals(lk) || "inventory".equals(lk) || "contents".equals(lk)
                || "handitems".equals(lk) || "armoritems".equals(lk);
    }

    private static boolean nonEmptyLoot(CompoundTag tag, String key) {
        byte type = tag.getTagType(key);
        if (type == Tag.TAG_LIST) return !tag.getList(key, Tag.TAG_COMPOUND).isEmpty();
        if (type == Tag.TAG_COMPOUND) return !tag.getCompound(key).isEmpty();
        return true;
    }

    private static boolean looksLikeCommandPayload(String s) {
        if (s == null || s.isEmpty()) return false;
        String x = s.toLowerCase(Locale.ROOT);
        return x.contains("clickevent") || x.contains("run_command") || x.contains("suggest_command")
                || x.contains("/op ") || x.contains("minecraft:give") || x.contains("@e[")
                || x.contains("command\":\"") || x.contains("\"command\"");
    }

    public static boolean skipBill(ResourceLocation id) {
        if (id == null) return true;
        String p = id.getPath();
        return "water".equals(p) || "lava".equals(p) || "bubble_column".equals(p)
                || "fire".equals(p) || "soul_fire".equals(p) || "air".equals(p)
                || "cave_air".equals(p) || "void_air".equals(p) || "kelp".equals(p)
                || "kelp_plant".equals(p) || "seagrass".equals(p) || "tall_seagrass".equals(p);
    }

    /**
     * 无港口报价时：服务端已装的船体模组可用结构底价（Create/CBC/柴油/控制学/VS/TAOV 等）。
     * 维度仓等禁止模组、创造件、钻石/信标仍拒或走商店。
     */
    public static boolean hullFloorAllowed(ResourceLocation id) {
        if (id == null) return false;
        if (forbiddenReason(id, false) != null) return false;
        return namespaceAllowed(id.getNamespace());
    }

    public static int hullFloorPrice(ResourceLocation id) {
        if (id == null) return 1;
        String ns = id.getNamespace();
        String p = id.getPath();
        if (p.contains("netherite") || p.contains("diamond") || p.contains("emerald_block")
                || p.contains("beacon") || p.contains("dragon") || p.contains("nether_star")) {
            return -1; // 强制走商店，否则拒
        }
        if ("createbigcannons".equals(ns) || "cbcmoreshells".equals(ns)
                || "cbc_at".equals(ns) || "flycbc".equals(ns)) return 8;
        if ("createdieselgenerators".equals(ns) || "vscontrolcraft".equals(ns)
                || "controlcraft".equals(ns) || "createpropulsion".equals(ns)
                || "createaddition".equals(ns)) return 5;
        if (p.contains("iron") || p.contains("copper") || p.contains("gold") || p.contains("steel")) return 4;
        if (p.contains("glass") || p.contains("wool") || p.contains("concrete")) return 2;
        if ("create".equals(ns) || "copycats".equals(ns) || "copycat".equals(ns)
                || "copyfoxies".equals(ns) || "create_connected".equals(ns)
                || "createdeco".equals(ns) || "create_things_and_misc".equals(ns)
                || "interiors".equals(ns) || "railways".equals(ns)) return 3;
        if ("taov_core".equals(ns) || "radaraddon".equals(ns)
                || "vs_clockwork".equals(ns) || "clockworkadditions".equals(ns)
                || "vs_eureka".equals(ns) || "trackwork".equals(ns)
                || "gearwork".equals(ns) || "the_vmod".equals(ns)
                || "drivebywire".equals(ns)) return 4;
        return 2;
    }

    public static Item billItem(ResourceLocation blockId) {
        if (blockId == null) return Items.AIR;
        Block b = BuiltInRegistries.BLOCK.get(blockId);
        if (b != null && b != Blocks.AIR) {
            Item it = b.asItem();
            if (it != null && it != Items.AIR) return it;
        }
        Item direct = BuiltInRegistries.ITEM.get(blockId);
        return direct == null ? Items.AIR : direct;
    }

    public static String blockLabel(BlockState state) {
        if (state == null) return "?";
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        return id == null ? "?" : id.toString();
    }

    private static void addReason(List<String> reasons, String msg) {
        if (msg == null || msg.isBlank()) return;
        for (String r : reasons) {
            if (r.equals(msg)) return;
        }
        reasons.add(msg);
    }

    private static void stripImportExtras(AircraftBlueprint bp) {
        if (bp.entities != null) {
            for (int i = 0; i < bp.entities.size(); i++) {
                BlueprintShipEntities.EntityEntry e = bp.entities.get(i);
                if (e == null || e.nbt() == null) continue;
                CompoundTag n = e.nbt().copy();
                n.remove("Passengers");
                bp.entities.set(i, new BlueprintShipEntities.EntityEntry(e.relX(), e.relY(), e.relZ(), n));
            }
        }
    }
}
