package com.yourname.radaraddon.shipyard;

import com.yourname.radaraddon.arena.ArenaOps;
import com.yourname.radaraddon.blueprint.AircraftBlueprint;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VS2ShipOps;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Rotation;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** 玩家设计局：目录、科技树前置、即时出库 / 蓝图建造订单。 */
public final class DesignBureauOps {

    private static final UUID NIL = new UUID(0, 0);
    private static final Map<UUID, UUID> VIEWED = new ConcurrentHashMap<>();

    private DesignBureauOps() {}

    public static void setViewed(ServerPlayer player, UUID bureauId) {
        if (player == null) return;
        if (bureauId == null || isNil(bureauId)) VIEWED.remove(player.getUUID());
        else VIEWED.put(player.getUUID(), bureauId);
    }

    public static DesignBureau find(ShipYardSavedData data, UUID id) {
        if (data == null || id == null) return null;
        for (DesignBureau b : data.bureaus) {
            if (b != null && id.equals(b.id)) return b;
        }
        return null;
    }

    public static DesignBureau findByOwner(ShipYardSavedData data, UUID owner) {
        if (data == null || owner == null) return null;
        for (DesignBureau b : data.bureaus) {
            if (b != null && owner.equals(b.ownerId)) return b;
        }
        return null;
    }

    public static DesignCatalogEntry findCatalog(ShipYardSavedData data, UUID catalogId) {
        if (data == null || catalogId == null) return null;
        for (DesignBureau b : data.bureaus) {
            if (b == null) continue;
            DesignCatalogEntry e = b.find(catalogId);
            if (e != null) return e;
        }
        return null;
    }

    public static AircraftBlueprint cloneBp(AircraftBlueprint src) {
        if (src == null) return null;
        try {
            return AircraftBlueprint.load(src.save());
        } catch (Exception e) {
            return null;
        }
    }

    public static String create(ServerPlayer player, String name, String tagline, String intro) {
        if (guard(player) != null) return guard(player);
        ShipYardSavedData data = ShipYardSavedData.get(player.server);
        if (findByOwner(data, player.getUUID()) != null) {
            return "§c你已经有一个设计局，可改名/简介";
        }
        DesignBureau b = new DesignBureau(UUID.randomUUID(), player.getUUID(), player.getGameProfile().getName());
        b.name = clamp(name, ShipYardConfig.MAX_BUREAU_NAME, player.getGameProfile().getName() + " 设计局");
        b.tagline = clamp(tagline, ShipYardConfig.MAX_TAGLINE, "");
        b.intro = clamp(intro, ShipYardConfig.MAX_INTRO, "");
        data.bureaus.add(b);
        VIEWED.put(player.getUUID(), b.id);
        data.setDirty();
        return "§a已成立设计局「" + b.name + "」";
    }

    public static String updateMeta(ServerPlayer player, String name, String tagline, String intro) {
        if (guard(player) != null) return guard(player);
        ShipYardSavedData data = ShipYardSavedData.get(player.server);
        DesignBureau b = findByOwner(data, player.getUUID());
        if (b == null) return "§c还没有设计局";
        if (name != null && !name.isBlank()) b.name = clamp(name, ShipYardConfig.MAX_BUREAU_NAME, b.name);
        if (tagline != null) b.tagline = clamp(tagline, ShipYardConfig.MAX_TAGLINE, "");
        if (intro != null) b.intro = clamp(intro, ShipYardConfig.MAX_INTRO, "");
        b.ownerName = player.getGameProfile().getName();
        data.setDirty();
        return "§a设计局档案已更新";
    }

    public static String submitVault(ServerPlayer player, UUID storageId, String displayName,
                                     int price, int cdSec, boolean instant) {
        if (guard(player) != null) return guard(player);
        ShipYardSavedData data = ShipYardSavedData.get(player.server);
        DesignBureau b = requireOwn(data, player);
        if (b == null) return "§c请先创立设计局";
        if (b.catalog.size() >= ShipYardConfig.MAX_BUREAU_SHIPS) {
            return "§c目录已满（" + ShipYardConfig.MAX_BUREAU_SHIPS + "）";
        }
        StoredShipRecord rec = data.profile(player.getUUID()).findVault(storageId);
        if (rec == null || rec.blueprint == null) return "§c请先在保管库点选自己的船";
        int[] harborOut = new int[1];
        String err = reviewForListing(player, rec.blueprint, harborOut);
        if (err != null) return err;
        int harbor = harborOut[0];
        // 目录只存剥空货物的船体，避免买家复制库存
        AircraftBlueprint bp = BlueprintImportScan.sanitize(rec.blueprint);
        if (bp == null) return "§c蓝图剥离失败";
        String nm = clamp(displayName, ShipYardConfig.MAX_SHIP_NAME,
                rec.displayName == null ? bp.name : rec.displayName);
        DesignCatalogEntry e = newEntry(b, player, nm, bp, price, cdSec, instant, harbor);
        b.catalog.add(e);
        data.unlocks(player.getUUID()).add(e.id);
        data.setDirty();
        return "§a已提交「" + e.displayName + "」· " + e.blocks() + " 块 · 港口造价 "
                + harbor + " 券 · 标价 " + e.price + " 券（含 10% 设计分成）· "
                + (e.instant() ? "现货即时出库" : ("蓝图建造 " + (e.buildCdMs / 1000) + "s"));
    }

    public static String submitQuote(ServerPlayer player, String displayName, int price, int cdSec) {
        if (guard(player) != null) return guard(player);
        ShipYardSavedData data = ShipYardSavedData.get(player.server);
        DesignBureau b = requireOwn(data, player);
        if (b == null) return "§c请先创立设计局";
        if (b.catalog.size() >= ShipYardConfig.MAX_BUREAU_SHIPS) {
            return "§c目录已满（" + ShipYardConfig.MAX_BUREAU_SHIPS + "）";
        }
        AircraftBlueprint src = BlueprintImportOps.peekQuotedBlueprint(player);
        if (src == null) return "§c请先在「蓝图」页上传审查通过";
        int[] harborOut = new int[1];
        String err = reviewForListing(player, src, harborOut);
        if (err != null) return err;
        int harbor = harborOut[0];
        AircraftBlueprint bp = BlueprintImportScan.sanitize(src);
        if (bp == null) return "§c蓝图复制失败";
        String nm = clamp(displayName, ShipYardConfig.MAX_SHIP_NAME, src.name);
        DesignCatalogEntry e = newEntry(b, player, nm, bp, price, cdSec, false, harbor);
        b.catalog.add(e);
        data.unlocks(player.getUUID()).add(e.id);
        data.setDirty();
        return "§a已把审查蓝图「" + e.displayName + "」列入建造目录 · " + e.blocks()
                + " 块 · 港口造价 " + harbor + " 券 · 标价 " + e.price + " 券（含 10% 设计分成）· CD "
                + (e.buildCdMs / 1000) + "s";
    }

    public static String unlist(ServerPlayer player, UUID catalogId) {
        if (guard(player) != null) return guard(player);
        ShipYardSavedData data = ShipYardSavedData.get(player.server);
        DesignBureau b = requireOwn(data, player);
        if (b == null) return "§c不是你的设计局";
        DesignCatalogEntry e = b.find(catalogId);
        if (e == null) return "§c目录中没有这型船";
        for (DesignOrder o : data.bureauOrders) {
            if (!o.claimed && catalogId.equals(o.catalogId)) {
                return "§c仍有未提船订单，无法下架";
            }
        }
        b.catalog.remove(e);
        for (DesignCatalogEntry other : b.catalog) {
            other.prereqIds.remove(catalogId);
        }
        data.setDirty();
        return "§e已从设计局下架「" + e.displayName + "」";
    }

    public static String toggleFree(ServerPlayer player, UUID catalogId) {
        if (guard(player) != null) return guard(player);
        ShipYardSavedData data = ShipYardSavedData.get(player.server);
        DesignBureau b = requireOwn(data, player);
        if (b == null) return "§c不是你的设计局";
        DesignCatalogEntry e = b.find(catalogId);
        if (e == null) return "§c目录中没有这型船";
        e.freeUnlock = !e.freeUnlock;
        data.setDirty();
        return e.freeUnlock ? "§a「" + e.displayName + "」可直接下单（无前置）"
                : "§e「" + e.displayName + "」需购买前置";
    }

    public static String togglePrereq(ServerPlayer player, UUID laterId, UUID preId) {
        if (guard(player) != null) return guard(player);
        ShipYardSavedData data = ShipYardSavedData.get(player.server);
        DesignBureau b = requireOwn(data, player);
        if (b == null) return "§c不是你的设计局";
        DesignCatalogEntry later = b.find(laterId);
        DesignCatalogEntry pre = b.find(preId);
        if (later == null || pre == null) return "§c请点选本局两型船";
        if (later.id.equals(pre.id)) return "§c不能把自己设为前置";
        if (later.prereqIds.remove(pre.id)) {
            data.setDirty();
            return "§e已取消前置「" + pre.displayName + "」→「" + later.displayName + "」";
        }
        if (later.prereqIds.size() >= ShipYardConfig.MAX_PREREQ) {
            return "§c前置最多 " + ShipYardConfig.MAX_PREREQ + " 型";
        }
        if (wouldCycle(b, later.id, pre.id)) return "§c会形成循环科技树";
        later.prereqIds.add(pre.id);
        data.setDirty();
        return "§a已设前置「" + pre.displayName + "」→「" + later.displayName + "」";
    }

    public static String setSort(ServerPlayer player, UUID catalogId, int order) {
        if (guard(player) != null) return guard(player);
        ShipYardSavedData data = ShipYardSavedData.get(player.server);
        DesignBureau b = requireOwn(data, player);
        if (b == null) return "§c不是你的设计局";
        DesignCatalogEntry e = b.find(catalogId);
        if (e == null) return "§c目录中没有这型船";
        e.sortOrder = Math.max(0, Math.min(99, order));
        data.setDirty();
        return "§a「" + e.displayName + "」购买顺序 " + e.sortOrder;
    }

    public static String setNotes(ServerPlayer player, UUID catalogId, String notes) {
        if (guard(player) != null) return guard(player);
        ShipYardSavedData data = ShipYardSavedData.get(player.server);
        DesignBureau b = requireOwn(data, player);
        if (b == null) return "§c不是你的设计局";
        DesignCatalogEntry e = b.find(catalogId);
        if (e == null) return "§c目录中没有这型船";
        e.manual = clamp(notes, ShipYardConfig.MAX_MANUAL, "");
        data.setDirty();
        return "§a已保存「" + e.displayName + "」设计批注";
    }

    public static int royaltyShare(int price) {
        if (price <= 0) return 0;
        return Math.max(1, Math.min(price, price / 10));
    }

    /** 港口审查同款造价；失败则按 1 块 1 券兜底。 */
    public static int harborCost(ServerPlayer player, AircraftBlueprint bp) {
        if (bp == null) return 0;
        try {
            BlueprintImportScan.Result scan = BlueprintImportScan.inspect(bp);
            if (scan != null && scan.billable != null && !scan.billable.isEmpty()) {
                TaovHarborPriceLookup.Quote q = TaovHarborPriceLookup.price(player, scan.billable);
                if (q != null && q.total > 0) return q.total;
            }
        } catch (Throwable ignored) {}
        return Math.max(1, bp.blockCount);
    }

    /** 标价 = 港口造价 + 10% 设计分成（买家实付）。 */
    public static int suggestedListPrice(int harbor) {
        int h = Math.max(0, harbor);
        if (h <= 0) return ShipYardConfig.MIN_PRICE;
        return Math.max(ShipYardConfig.MIN_PRICE, h + royaltyShare(h));
    }

    /**
     * 上架/出售前的港口审查：须通过 {@link BlueprintImportScan#inspect} 且有港口造价，
     * 且「造价 + 10% 分成」不超过 {@link ShipYardConfig#MAX_PRICE}。通过时 harborOut[0] 为港口造价。
     */
    private static String reviewForListing(ServerPlayer player, AircraftBlueprint src, int[] harborOut) {
        if (src == null) return "§c蓝图为空";
        BlueprintImportScan.Result scan = BlueprintImportScan.inspect(src);
        if (scan == null || !scan.passed) {
            return "§c港口审查不通过：" + (scan == null ? "无法审查" : String.join("；", scan.reasons));
        }
        TaovHarborPriceLookup.Quote q = TaovHarborPriceLookup.price(player, scan.billable);
        if (q == null || !q.rejects.isEmpty() || q.total <= 0) {
            return "§c无法按港口计价：" + (q == null || q.rejects.isEmpty() ? "无法计价" : String.join("；", q.rejects));
        }
        int floor = suggestedListPrice(q.total);
        if (floor > ShipYardConfig.MAX_PRICE) {
            return "§c港口造价 " + q.total + " 券（含分成 " + floor + "）超过设计局标价上限 "
                    + ShipYardConfig.MAX_PRICE + "，无法上架/出售";
        }
        harborOut[0] = q.total;
        return null;
    }

    public static String buy(ServerPlayer player, UUID catalogId) {
        if (guard(player) != null) return guard(player);
        ShipYardSavedData data = ShipYardSavedData.get(player.server);
        DesignCatalogEntry e = findCatalog(data, catalogId);
        if (e == null || e.blueprint == null) return "§c该型船已下架";
        DesignBureau b = find(data, e.bureauId);
        if (b == null) return "§c设计局不存在";
        Set<UUID> owned = data.unlocks(player.getUUID());
        if (!prereqsMet(e, owned)) {
            return "§c需先购买前置舰：" + prereqNames(b, e);
        }
        if (!ChequeCurrency.itemsPresent()) return "§c需要绿宝石券（taov_core:emerald_cheque）";
        // 旧目录条目可能未审查/标价低于港口造价：按买家处港口价重新兜底
        int[] harborOut = new int[1];
        String review = reviewForListing(player, e.blueprint, harborOut);
        if (review != null) return review + "（该型船暂停出售）";
        int floor = suggestedListPrice(harborOut[0]);
        int price = Math.max(ShipYardConfig.MIN_PRICE, Math.min(ShipYardConfig.MAX_PRICE, Math.max(floor, e.price)));
        // 自购不给自己分成，避免绕过港口价
        boolean selfBuy = player.getUUID().equals(e.ownerId);
        PlayerYardProfile buyer = data.profile(player.getUUID());
        if (e.instant()) {
            if (!buyer.canBindMore()) {
                return "§c世界绑定已满，请先入库或解绑再提现货";
            }
            if (!ChequeCurrency.tryTake(player, price)) {
                return "§c支票不足（需要 " + price + "）";
            }
            String err = deployBound(player, data, e);
            if (err != null) {
                ChequeCurrency.giveChequePoints(player, price);
                return err;
            }
            owned.add(e.id);
            int royalty = selfBuy ? 0 : royaltyShare(price);
            creditSeller(data, e.ownerId, royalty);
            data.setDirty();
            return "§a现货出库「" + e.displayName + "」· 造价 " + price + " 券 · 设计分成 "
                    + royalty + "（10%）";
        }
        int pending = 0;
        for (DesignOrder o : data.bureauOrders) {
            if (!o.claimed && player.getUUID().equals(o.buyerId)) pending++;
        }
        if (pending >= ShipYardConfig.MAX_CONCURRENT_ORDERS) {
            return "§c建造订单已满（" + ShipYardConfig.MAX_CONCURRENT_ORDERS + "），请先提船";
        }
        if (!ChequeCurrency.tryTake(player, price)) {
            return "§c支票不足（需要 " + price + "）";
        }
        long ready = System.currentTimeMillis() + Math.max(ShipYardConfig.MIN_BUILD_CD_MS, e.buildCdMs);
        DesignOrder o = new DesignOrder(UUID.randomUUID(), player.getUUID(), e.id, e.bureauId,
                e.displayName, price, ready);
        data.bureauOrders.add(o);
        owned.add(e.id);
        int royalty = selfBuy ? 0 : royaltyShare(price);
        creditSeller(data, e.ownerId, royalty);
        data.setDirty();
        return "§a已下单「" + e.displayName + "」· 建造 "
                + Math.max(1, e.buildCdMs / 1000) + "s 后可提船 · 造价 " + price
                + " 券 · 设计分成 " + royalty + "（10%）";
    }

    public static String claim(ServerPlayer player, UUID orderId) {
        if (guard(player) != null) return guard(player);
        ShipYardSavedData data = ShipYardSavedData.get(player.server);
        DesignOrder o = null;
        for (DesignOrder x : data.bureauOrders) {
            if (x != null && orderId.equals(x.id)) {
                o = x;
                break;
            }
        }
        if (o == null || !player.getUUID().equals(o.buyerId)) return "§c找不到这份订单";
        if (o.claimed) return "§e已经提过船";
        long now = System.currentTimeMillis();
        if (now < o.readyAtMs) {
            return "§c船坞还在建造，剩余 " + Math.max(1, (o.readyAtMs - now) / 1000) + " 秒";
        }
        PlayerYardProfile buyer = data.profile(player.getUUID());
        if (!buyer.canBindMore()) return "§c世界绑定已满，请先入库或解绑再提船";
        DesignCatalogEntry e = findCatalog(data, o.catalogId);
        if (e == null || e.blueprint == null) return "§c该型船已下架，请联系设计局";
        String err = deployBound(player, data, e);
        if (err != null) return err;
        o.claimed = true;
        data.setDirty();
        return "§a建造完成，已提船「" + e.displayName + "」";
    }

    public static String openBureau(ServerPlayer player, UUID bureauId) {
        if (player == null) return "§c无效玩家";
        setViewed(player, bureauId);
        return null;
    }

    public static void fillSnapshot(ShipYardSnapshot s, ServerPlayer player, ShipYardSavedData data) {
        if (s == null || player == null || data == null) return;
        UUID pid = player.getUUID();
        UUID viewed = VIEWED.get(pid);
        DesignBureau own = findByOwner(data, pid);
        if (viewed == null && own != null) viewed = own.id;
        DesignBureau shown = find(data, viewed);
        if (shown == null && !data.bureaus.isEmpty()) shown = data.bureaus.get(0);
        if (shown != null) viewed = shown.id;
        s.viewedBureauId = viewed == null ? NIL : viewed;

        int n = Math.min(48, data.bureaus.size());
        for (int i = 0; i < n; i++) {
            DesignBureau b = data.bureaus.get(i);
            if (b == null) continue;
            s.bureaus.add(new ShipYardSnapshot.BureauMeta(
                    b.id, b.ownerName, b.name, b.tagline, b.intro,
                    b.catalog.size(), pid.equals(b.ownerId)));
        }

        Set<UUID> owned = data.unlocks(pid);
        long now = System.currentTimeMillis();
        if (shown != null) {
            List<DesignCatalogEntry> cats = new ArrayList<>(shown.catalog);
            cats.sort(Comparator.comparingInt((DesignCatalogEntry e) -> e.sortOrder)
                    .thenComparing(e -> e.displayName, String.CASE_INSENSITIVE_ORDER));
            int m = Math.min(ShipYardConfig.MAX_BUREAU_SHIPS, cats.size());
            for (int i = 0; i < m; i++) {
                DesignCatalogEntry e = cats.get(i);
                AircraftBlueprint bp = e.blueprint;
                ShipYardPreviewData pv = ShipYardPreviewData.metaOnly(bp);
                boolean have = owned.contains(e.id);
                boolean locked = !have && !prereqsMet(e, owned);
                long readyAt = 0;
                for (DesignOrder o : data.bureauOrders) {
                    if (o.claimed || !pid.equals(o.buyerId) || !e.id.equals(o.catalogId)) continue;
                    readyAt = o.readyAtMs;
                    break;
                }
                List<UUID> pre = new ArrayList<>(e.prereqIds);
                while (pre.size() > ShipYardConfig.MAX_PREREQ) pre.remove(pre.size() - 1);
                int sx = bp == null ? 0 : bp.sizeX;
                int sy = bp == null ? 0 : bp.sizeY;
                int sz = bp == null ? 0 : bp.sizeZ;
                s.catalog.add(new ShipYardSnapshot.CatalogMeta(
                        e.id, shown.id, e.displayName, e.kind, e.price, e.buildCdMs,
                        e.blocks(), sx, sy, sz, e.sortOrder, e.freeUnlock, have, locked,
                        readyAt, pre, pv.analysis,
                        pv.top, pv.side, pv.front, pv.back,
                        pv.topElev, pv.sideElev, pv.topLayer, pv.sideLayer, pv.notes,
                        e.manual == null ? "" : e.manual));
            }
        }

        int oc = 0;
        for (DesignOrder o : data.bureauOrders) {
            if (o == null || o.claimed || !pid.equals(o.buyerId)) continue;
            s.orders.add(new ShipYardSnapshot.OrderMeta(o.id, o.catalogId, o.shipName, o.price,
                    o.readyAtMs, Math.max(0, o.readyAtMs - now)));
            if (++oc >= 16) break;
        }
        int uc = 0;
        for (UUID u : owned) {
            if (u == null) continue;
            s.unlocked.add(u);
            if (++uc >= 64) break;
        }
    }

    public static void loadUnlocks(ShipYardSavedData d, CompoundTag tag) {
        ListTag list = tag.getList("bureauUnlocks", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag c = list.getCompound(i);
            if (!c.hasUUID("p")) continue;
            UUID p = c.getUUID("p");
            LinkedHashSet<UUID> set = d.unlocks(p);
            ListTag ids = c.getList("ids", Tag.TAG_COMPOUND);
            for (int j = 0; j < ids.size(); j++) {
                CompoundTag u = ids.getCompound(j);
                if (u.hasUUID("id")) set.add(u.getUUID("id"));
            }
        }
    }

    public static void saveUnlocks(ShipYardSavedData d, CompoundTag tag) {
        ListTag list = new ListTag();
        for (Map.Entry<UUID, LinkedHashSet<UUID>> e : d.bureauUnlocks.entrySet()) {
            if (e.getKey() == null || e.getValue() == null || e.getValue().isEmpty()) continue;
            CompoundTag c = new CompoundTag();
            c.putUUID("p", e.getKey());
            ListTag ids = new ListTag();
            for (UUID u : e.getValue()) {
                if (u == null) continue;
                CompoundTag x = new CompoundTag();
                x.putUUID("id", u);
                ids.add(x);
            }
            c.put("ids", ids);
            list.add(c);
        }
        tag.put("bureauUnlocks", list);
    }

    private static DesignCatalogEntry newEntry(DesignBureau b, ServerPlayer player, String name,
                                               AircraftBlueprint bp, int price, int cdSec, boolean instant,
                                               int harbor) {
        DesignCatalogEntry e = new DesignCatalogEntry(UUID.randomUUID(), b.id, player.getUUID(), name);
        e.blueprint = bp;
        int floor = suggestedListPrice(harbor);
        int list = price <= 0 ? floor : Math.max(floor, price);
        e.price = Math.max(ShipYardConfig.MIN_PRICE, Math.min(ShipYardConfig.MAX_PRICE, list));
        e.sortOrder = b.catalog.size();
        if (instant) {
            e.kind = DesignCatalogEntry.KIND_INSTANT;
            e.buildCdMs = 0;
        } else {
            e.kind = DesignCatalogEntry.KIND_BUILD;
            long cd = cdSec > 0 ? cdSec * 1000L : ShipYardConfig.defaultBuildCdMs(e.blocks());
            e.buildCdMs = ShipYardConfig.clampBuildCdMs(cd);
        }
        if (bp != null && (bp.name == null || bp.name.isBlank())) bp.name = name;
        return e;
    }

    private static String deployBound(ServerPlayer player, ShipYardSavedData data, DesignCatalogEntry e) {
        PlayerYardProfile buyer = data.profile(player.getUUID());
        // 旧目录条目可能带货物：每次放出都用剥空的副本
        AircraftBlueprint clean = BlueprintImportScan.sanitize(e.blueprint);
        if (clean == null) return "§c蓝图剥离失败，船未生成";
        ServerLevel level = player.serverLevel();
        BlockPos origin = FullShipIO.originAbovePlayer(player.position(), clean, level);
        Object ship = FullShipIO.deployKeepItems(level, clean, origin, Rotation.NONE);
        if (ship == null) return "§c放出失败，船未生成";
        long newId = VS2ReflectionHelper.getShipId(ship);
        String name = e.displayName;
        if (name != null && !name.isBlank()) {
            VS2ShipOps.renameShip(ship, name);
        }
        buyer.addBound(newId);
        data.worldClaims.put(newId, player.getUUID());
        data.unclaimedSeenSince.remove(newId);
        return null;
    }

    /** 玩家下线：清掉其浏览中的设计局。 */
    public static void forgetPlayer(UUID playerId) {
        if (playerId != null) VIEWED.remove(playerId);
    }

    /** 服务端停止：单人切换存档时清空。 */
    public static void clearAll() {
        VIEWED.clear();
    }

    private static void creditSeller(ShipYardSavedData data, UUID ownerId, int price) {
        if (ownerId == null || price <= 0) return;
        PlayerYardProfile seller = data.profile(ownerId);
        seller.pendingBalance += price;
    }

    private static boolean prereqsMet(DesignCatalogEntry e, Set<UUID> owned) {
        if (e == null) return false;
        if (e.freeUnlock || e.prereqIds.isEmpty()) return true;
        for (UUID p : e.prereqIds) {
            if (p != null && !owned.contains(p)) return false;
        }
        return true;
    }

    private static String prereqNames(DesignBureau b, DesignCatalogEntry e) {
        StringBuilder sb = new StringBuilder();
        for (UUID id : e.prereqIds) {
            DesignCatalogEntry p = b.find(id);
            if (p == null) continue;
            if (sb.length() > 0) sb.append(" / ");
            sb.append(p.displayName);
        }
        return sb.length() == 0 ? "—" : sb.toString();
    }

    private static boolean wouldCycle(DesignBureau b, UUID later, UUID pre) {
        Set<UUID> seen = new HashSet<>();
        return reaches(b, pre, later, seen);
    }

    private static boolean reaches(DesignBureau b, UUID from, UUID target, Set<UUID> seen) {
        if (from == null || !seen.add(from)) return false;
        if (from.equals(target)) return true;
        DesignCatalogEntry e = b.find(from);
        if (e == null) return false;
        for (UUID p : e.prereqIds) {
            if (reaches(b, p, target, seen)) return true;
        }
        return false;
    }

    private static DesignBureau requireOwn(ShipYardSavedData data, ServerPlayer player) {
        return findByOwner(data, player.getUUID());
    }

    private static String guard(ServerPlayer player) {
        if (player == null) return "§c无效玩家";
        if (ArenaOps.blocksShipYard(player)) return "§c对战中禁用";
        return null;
    }

    private static boolean isNil(UUID u) {
        return u == null || (u.getMostSignificantBits() == 0 && u.getLeastSignificantBits() == 0);
    }

    private static String clamp(String s, int max, String fallback) {
        if (s == null || s.isBlank()) return fallback == null ? "" : fallback;
        s = s.trim();
        if (s.length() > max) s = s.substring(0, max);
        return s;
    }
}
