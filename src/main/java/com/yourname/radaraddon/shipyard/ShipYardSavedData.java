package com.yourname.radaraddon.shipyard;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class ShipYardSavedData extends SavedData {

    public static final String DATA_NAME = "radaraddon_shipyard";

    /** playerId → profile */
    final YardFactory factory=new YardFactory();
    public final Map<UUID, PlayerYardProfile> profiles = new HashMap<>();
    /** shipId → binder playerId（世界上的认领） */
    public final Map<Long, UUID> worldClaims = new HashMap<>();
    /** shipId → 首次发现为无主的时间（世上未认领计时） */
    public final Map<Long, Long> unclaimedSeenSince = new HashMap<>();
    public final List<UnclaimedShipRecord> unclaimed = new ArrayList<>();
    public final List<MarketListing> market = new ArrayList<>();
    /** 回收站放出/删除公开审计（7 天） */
    public final List<RecycleBinAuditEntry> recycleAudit = new ArrayList<>();
    /** 蓝图上传审查记录（7 天，/vsphys imports） */
    public final List<BlueprintImportAuditEntry> importAudit = new ArrayList<>();
    /** 玩家设计局 */
    public final List<DesignBureau> bureaus = new ArrayList<>();
    public final List<DesignOrder> bureauOrders = new ArrayList<>();
    /** playerId → 已购买/下单的目录 UUID */
    public final Map<UUID, LinkedHashSet<UUID>> bureauUnlocks = new HashMap<>();
    /** shipId → 回收豁免到期时间（飞机库坞申请，毫秒 epoch） */
    public final Map<Long, Long> bayProtectUntil = new HashMap<>();
    /** 投保船的世界 id → 投保人（EW-06 瞬态索引，不存盘；读档时重建，见 {@link InsuranceHooks}） */
    public final Map<Long, UUID> insuredLive = new HashMap<>();
    /** 世上无人认领船满 24h 自动入库回收站（可在 vsphys GUI 开关） */
    public boolean autoReclaimUnclaimedWorld = false;
    /** 主人离线 7 天：世界认领船自动收进其保管库（vsphys 开关） */
    public boolean autoReclaimOwnerOffline = false;
    /** 市场挂牌 3 天未售 → 回收站（vsphys 开关） */
    public boolean autoMarketExpire = false;
    /** 回收站无人认领记录满 14 天自动删除（vsphys 开关） */
    public boolean autoExpireUnclaimed = false;
    /** 物理 TPS 长期偏低时排障告警（vsphys；真正删船须点「审核排障」） */
    public boolean autoPhysRemediation = false;
    /** &lt;1 时启动会把上面自动项打成关（旧档一次性迁移） */
    public int vsphysAutoRev = 0;
    /** 普通玩家能否用 /myship 与船坞 GUI；OP 始终可。默认开。 */
    public boolean allowPlayerMyship = true;

    /** 追加审计并清理过期；调用方负责 setDirty */
    public void appendRecycleAudit(RecycleBinAuditEntry entry) {
        if (entry == null) return;
        pruneRecycleAudit(System.currentTimeMillis());
        recycleAudit.add(0, entry);
        while (recycleAudit.size() > 256) {
            recycleAudit.remove(recycleAudit.size() - 1);
        }
    }

    public void appendImportAudit(BlueprintImportAuditEntry entry) {
        if (entry == null) return;
        pruneImportAudit(System.currentTimeMillis());
        importAudit.add(0, entry);
        while (importAudit.size() > BlueprintImportAuditEntry.MAX_KEEP) {
            importAudit.remove(importAudit.size() - 1);
        }
    }

    public void pruneImportAudit(long now) {
        importAudit.removeIf(e -> e.expired(now));
    }

    public void pruneRecycleAudit(long now) {
        recycleAudit.removeIf(e -> e.expired(now));
    }

    public boolean isShipReclaimProtected(long shipId, long nowMs) {
        Long until = bayProtectUntil.get(shipId);
        return until != null && until > nowMs;
    }

    /** 为船申请/续期回收豁免；返回实际写入的到期时间 */
    public long grantBayProtect(long shipId, long untilMs) {
        Long cur = bayProtectUntil.get(shipId);
        if (cur != null && cur >= untilMs) return cur;
        bayProtectUntil.put(shipId, untilMs);
        return untilMs;
    }

    /** 清理过期豁免；有变更返回 true */
    public boolean pruneBayProtect(long nowMs) {
        int before = bayProtectUntil.size();
        bayProtectUntil.entrySet().removeIf(e -> e.getValue() == null || e.getValue() <= nowMs);
        return bayProtectUntil.size() != before;
    }

    public static ShipYardSavedData get(MinecraftServer server) {
        ServerLevel overworld = server.overworld();
        return overworld.getDataStorage().computeIfAbsent(
                ShipYardSavedData::load, ShipYardSavedData::new, DATA_NAME);
    }

    public static ShipYardSavedData get(ServerLevel level) {
        return get(level.getServer());
    }

    public PlayerYardProfile profile(UUID id) {
        return profiles.computeIfAbsent(id, PlayerYardProfile::new);
    }

    public PlayerYardProfile findProfile(UUID id) {
        return profiles.get(id);
    }

    public MarketListing findListing(UUID listingId) {
        for (MarketListing m : market) {
            if (m.listingId.equals(listingId)) return m;
        }
        return null;
    }

    public UnclaimedShipRecord findUnclaimed(UUID id) {
        for (UnclaimedShipRecord u : unclaimed) {
            if (u.id.equals(id)) return u;
        }
        return null;
    }

    public int listingsBySeller(UUID seller) {
        int n = 0;
        for (MarketListing m : market) {
            if (m.sellerId.equals(seller)) n++;
        }
        return n;
    }

    public LinkedHashSet<UUID> unlocks(UUID playerId) {
        return bureauUnlocks.computeIfAbsent(playerId, k -> new LinkedHashSet<>());
    }

    public DesignBureau findBureau(UUID id) {
        return DesignBureauOps.find(this, id);
    }

    public DesignCatalogEntry findCatalog(UUID id) {
        return DesignBureauOps.findCatalog(this, id);
    }
    public boolean canAccessVaultOwner(UUID actor, UUID vaultOwner) {
        if (actor.equals(vaultOwner)) return true;
        PlayerYardProfile owner = profiles.get(vaultOwner);
        return owner != null && owner.partners.contains(actor);
    }

    public List<UUID> accessibleVaultOwners(UUID actor) {
        List<UUID> out = new ArrayList<>();
        out.add(actor);
        for (PlayerYardProfile p : profiles.values()) {
            if (p.partners.contains(actor) && !out.contains(p.playerId)) {
                out.add(p.playerId);
            }
        }
        return out;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag profilesTag = new ListTag();
        for (PlayerYardProfile p : profiles.values()) profilesTag.add(p.save());
        tag.put("profiles", profilesTag);

        ListTag claims = new ListTag();
        for (Map.Entry<Long, UUID> e : worldClaims.entrySet()) {
            CompoundTag c = new CompoundTag();
            c.putLong("ship", e.getKey());
            c.putUUID("owner", e.getValue());
            claims.add(c);
        }
        tag.put("claims", claims);

        ListTag seen = new ListTag();
        for (Map.Entry<Long, Long> e : unclaimedSeenSince.entrySet()) {
            CompoundTag c = new CompoundTag();
            c.putLong("ship", e.getKey());
            c.putLong("since", e.getValue());
            seen.add(c);
        }
        tag.put("seen", seen);

        ListTag unc = new ListTag();
        for (UnclaimedShipRecord u : unclaimed) unc.add(u.save());
        tag.put("unclaimed", unc);

        ListTag mkt = new ListTag();
        for (MarketListing m : market) mkt.add(m.save());
        tag.put("market", mkt);

        pruneRecycleAudit(System.currentTimeMillis());
        ListTag audit = new ListTag();
        for (RecycleBinAuditEntry e : recycleAudit) audit.add(e.save());
        tag.put("recycleAudit", audit);

        pruneImportAudit(System.currentTimeMillis());
        ListTag imports = new ListTag();
        for (BlueprintImportAuditEntry e : importAudit) imports.add(e.save());
        tag.put("importAudit", imports);

        ListTag protect = new ListTag();
        pruneBayProtect(System.currentTimeMillis());
        for (Map.Entry<Long, Long> e : bayProtectUntil.entrySet()) {
            CompoundTag c = new CompoundTag();
            c.putLong("ship", e.getKey());
            c.putLong("until", e.getValue());
            protect.add(c);
        }
        tag.put("bayProtect", protect);

        tag.putBoolean("autoReclaimUnclaimed", autoReclaimUnclaimedWorld);
        tag.putBoolean("autoReclaimOwnerOffline", autoReclaimOwnerOffline);
        tag.putBoolean("autoMarketExpire", autoMarketExpire);
        tag.putBoolean("autoExpireUnclaimed", autoExpireUnclaimed);
        tag.putBoolean("autoPhysRemediation", autoPhysRemediation);
        tag.putInt("vsphysAutoRev", vsphysAutoRev);
        tag.putBoolean("allowPlayerMyship", allowPlayerMyship);

        ListTag burs = new ListTag();
        for (DesignBureau b : bureaus) {
            if (b != null) burs.add(b.save());
        }
        tag.put("bureaus", burs);
        ListTag ords = new ListTag();
        for (DesignOrder o : bureauOrders) {
            if (o != null && !o.claimed) ords.add(o.save());
        }
        tag.put("bureauOrders", ords);
        DesignBureauOps.saveUnlocks(this, tag);
        factory.save(tag);
        return tag;
    }

    public static ShipYardSavedData load(CompoundTag tag) {
        ShipYardSavedData d = new ShipYardSavedData();
        d.factory.load(tag);
        ListTag profilesTag = tag.getList("profiles", Tag.TAG_COMPOUND);
        for (int i = 0; i < profilesTag.size(); i++) {
            PlayerYardProfile p = PlayerYardProfile.load(profilesTag.getCompound(i));
            if (p != null) d.profiles.put(p.playerId, p);
        }
        ListTag claims = tag.getList("claims", Tag.TAG_COMPOUND);
        for (int i = 0; i < claims.size(); i++) {
            CompoundTag c = claims.getCompound(i);
            if (c.hasUUID("owner")) d.worldClaims.put(c.getLong("ship"), c.getUUID("owner"));
        }
        ListTag seen = tag.getList("seen", Tag.TAG_COMPOUND);
        for (int i = 0; i < seen.size(); i++) {
            CompoundTag c = seen.getCompound(i);
            d.unclaimedSeenSince.put(c.getLong("ship"), c.getLong("since"));
        }
        ListTag unc = tag.getList("unclaimed", Tag.TAG_COMPOUND);
        for (int i = 0; i < unc.size(); i++) {
            UnclaimedShipRecord u = UnclaimedShipRecord.load(unc.getCompound(i));
            if (u != null) d.unclaimed.add(u);
        }
        ListTag mkt = tag.getList("market", Tag.TAG_COMPOUND);
        for (int i = 0; i < mkt.size(); i++) {
            MarketListing m = MarketListing.load(mkt.getCompound(i));
            if (m != null) d.market.add(m);
        }
        ListTag audit = tag.getList("recycleAudit", Tag.TAG_COMPOUND);
        long now = System.currentTimeMillis();
        for (int i = 0; i < audit.size(); i++) {
            RecycleBinAuditEntry e = RecycleBinAuditEntry.load(audit.getCompound(i));
            if (e != null && !e.expired(now)) d.recycleAudit.add(e);
        }
        ListTag imports = tag.getList("importAudit", Tag.TAG_COMPOUND);
        for (int i = 0; i < imports.size(); i++) {
            BlueprintImportAuditEntry e = BlueprintImportAuditEntry.load(imports.getCompound(i));
            if (e != null && !e.expired(now)) d.importAudit.add(e);
        }
        ListTag protect = tag.getList("bayProtect", Tag.TAG_COMPOUND);
        for (int i = 0; i < protect.size(); i++) {
            CompoundTag c = protect.getCompound(i);
            long until = c.getLong("until");
            if (until > now) d.bayProtectUntil.put(c.getLong("ship"), until);
        }
        if (tag.contains("autoReclaimUnclaimed")) {
            d.autoReclaimUnclaimedWorld = tag.getBoolean("autoReclaimUnclaimed");
        }
        if (tag.contains("autoReclaimOwnerOffline")) {
            d.autoReclaimOwnerOffline = tag.getBoolean("autoReclaimOwnerOffline");
        }
        if (tag.contains("autoMarketExpire")) {
            d.autoMarketExpire = tag.getBoolean("autoMarketExpire");
        }
        if (tag.contains("autoExpireUnclaimed")) {
            d.autoExpireUnclaimed = tag.getBoolean("autoExpireUnclaimed");
        }
        if (tag.contains("autoPhysRemediation")) {
            d.autoPhysRemediation = tag.getBoolean("autoPhysRemediation");
        }
        if (tag.contains("vsphysAutoRev")) {
            d.vsphysAutoRev = tag.getInt("vsphysAutoRev");
        }
        if (tag.contains("allowPlayerMyship")) {
            d.allowPlayerMyship = tag.getBoolean("allowPlayerMyship");
        }
        ListTag burs = tag.getList("bureaus", Tag.TAG_COMPOUND);
        for (int i = 0; i < burs.size(); i++) {
            DesignBureau b = DesignBureau.load(burs.getCompound(i));
            if (b != null) d.bureaus.add(b);
        }
        ListTag ords = tag.getList("bureauOrders", Tag.TAG_COMPOUND);
        for (int i = 0; i < ords.size(); i++) {
            DesignOrder o = DesignOrder.load(ords.getCompound(i));
            if (o != null && !o.claimed) d.bureauOrders.add(o);
        }
        DesignBureauOps.loadUnlocks(d, tag);
        InsuranceHooks.rebuildIndex(d);
        return d;
    }
}
