package com.yourname.radaraddon.shipyard;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** 玩家船坞档案：共享成员、保管库、货款、CD */
public final class PlayerYardProfile {

    public final UUID playerId;
    public String lastKnownName = "";
    /** 被共享者（不含自己），最多 3 人 → 组共 4 人 */
    public final Set<UUID> partners = new LinkedHashSet<>();
    public final List<StoredShipRecord> vault = new ArrayList<>();
    /** 玩家可见操作审计（新在前） */
    public final List<YardAuditEntry> audit = new ArrayList<>();
    public long pendingBalance; // cheque 点数
    public long lastActionMs;   // 出入库 CD
    public long lastSeenMs;     // 上次上线（现实时间）

    /** 世界上绑定的船（最多 {@link ShipYardConfig#MAX_BOUND_SHIPS}） */
    public final List<BoundEntry> boundShips = new ArrayList<>();
    /**
     * 兼容旧字段：始终等于第一艘绑定船 ID，0 = 无。
     * 读写请走 {@link #primaryBoundId()} / {@link #addBound} / {@link #removeBound}。
     */
    public long boundShipId;
    public long boundSinceMs;
    /** 当前船体保险（每人一张；过期或理赔后清空） */
    public HullInsurancePolicy insurance;

    public PlayerYardProfile(UUID playerId) {
        this.playerId = playerId;
        this.lastSeenMs = System.currentTimeMillis();
    }

    public int memberCount() {
        return 1 + Math.min(partners.size(), ShipYardConfig.MAX_GROUP_MEMBERS - 1);
    }

    public int slotCap() {
        return ShipYardConfig.slotCap(memberCount());
    }

    public int vaultUsed() {
        return vault.size();
    }

    public int boundCount() {
        return boundShips.size();
    }

    public boolean canBindMore() {
        return boundShips.size() < ShipYardConfig.MAX_BOUND_SHIPS;
    }

    public long primaryBoundId() {
        return boundShips.isEmpty() ? 0L : boundShips.get(0).shipId;
    }

    public boolean isBound(long shipId) {
        if (shipId <= 0) return false;
        for (BoundEntry e : boundShips) {
            if (e != null && e.shipId == shipId) return true;
        }
        return false;
    }

    public BoundEntry findBound(long shipId) {
        if (shipId <= 0) return null;
        for (BoundEntry e : boundShips) {
            if (e != null && e.shipId == shipId) return e;
        }
        return null;
    }

    public BoundEntry findBoundByOrigin(UUID storageId) {
        if (storageId == null
                || (storageId.getMostSignificantBits() == 0 && storageId.getLeastSignificantBits() == 0)) {
            return null;
        }
        for (BoundEntry e : boundShips) {
            if (e != null && storageId.equals(e.originStorageId)) return e;
        }
        return null;
    }

    public BoundEntry addBound(long shipId) {
        if (shipId <= 0) return null;
        BoundEntry existing = findBound(shipId);
        if (existing != null) return existing;
        if (!canBindMore()) return null;
        BoundEntry e = new BoundEntry();
        e.shipId = shipId;
        e.sinceMs = System.currentTimeMillis();
        boundShips.add(e);
        syncLegacy();
        return e;
    }

    public boolean removeBound(long shipId) {
        if (shipId <= 0) return false;
        boolean removed = boundShips.removeIf(e -> e != null && e.shipId == shipId);
        if (removed) syncLegacy();
        return removed;
    }

    public void replaceBound(long oldId, long newId) {
        if (oldId <= 0 || newId <= 0) return;
        for (BoundEntry e : boundShips) {
            if (e != null && e.shipId == oldId) {
                e.shipId = newId;
                e.lastName = "";
                syncLegacy();
                return;
            }
        }
        if (findBound(newId) == null) addBound(newId);
    }

    public void syncLegacy() {
        BoundEntry first = boundShips.isEmpty() ? null : boundShips.get(0);
        boundShipId = first == null ? 0L : first.shipId;
        boundSinceMs = first == null ? 0L : first.sinceMs;
    }

    public boolean canAddPartner() {
        return partners.size() < ShipYardConfig.MAX_GROUP_MEMBERS - 1;
    }

    public boolean onCooldown(long now) {
        return now - lastActionMs < ShipYardConfig.RETRIEVE_COOLDOWN_MS;
    }

    public long cooldownLeftMs(long now) {
        long left = ShipYardConfig.RETRIEVE_COOLDOWN_MS - (now - lastActionMs);
        return Math.max(0, left);
    }

    public StoredShipRecord findVault(UUID storageId) {
        for (StoredShipRecord s : vault) {
            if (s.storageId.equals(storageId)) return s;
        }
        return null;
    }

    public void appendAudit(YardAuditEntry entry) {
        if (entry == null) return;
        long now = System.currentTimeMillis();
        audit.removeIf(e -> e.expired(now));
        audit.add(0, entry);
        while (audit.size() > YardAuditEntry.MAX_PER_PLAYER) {
            audit.remove(audit.size() - 1);
        }
    }

    public CompoundTag save() {
        syncLegacy();
        CompoundTag t = new CompoundTag();
        t.putUUID("id", playerId);
        t.putString("name", lastKnownName);
        t.putLong("bal", pendingBalance);
        t.putLong("cd", lastActionMs);
        t.putLong("seen", lastSeenMs);
        t.putLong("bound", boundShipId);
        t.putLong("boundSince", boundSinceMs);
        ListTag bounds = new ListTag();
        for (BoundEntry e : boundShips) {
            if (e != null && e.shipId > 0) bounds.add(e.save());
        }
        t.put("bounds", bounds);
        ListTag p = new ListTag();
        for (UUID u : partners) {
            p.add(NbtUtils.createUUID(u));
        }
        t.put("partners", p);
        ListTag v = new ListTag();
        for (StoredShipRecord s : vault) v.add(s.save());
        t.put("vault", v);
        long now = System.currentTimeMillis();
        audit.removeIf(e -> e.expired(now));
        ListTag a = new ListTag();
        for (YardAuditEntry e : audit) a.add(e.save());
        t.put("audit", a);
        if (insurance != null && insurance.isActive(System.currentTimeMillis())) {
            t.put("insurance", insurance.save());
        }
        return t;
    }

    public static PlayerYardProfile load(CompoundTag t) {
        if (t == null || !t.hasUUID("id")) return null;
        PlayerYardProfile p = new PlayerYardProfile(t.getUUID("id"));
        p.lastKnownName = t.getString("name");
        p.pendingBalance = t.getLong("bal");
        p.lastActionMs = t.getLong("cd");
        p.lastSeenMs = t.contains("seen") ? t.getLong("seen") : System.currentTimeMillis();
        if (t.contains("bounds", Tag.TAG_LIST)) {
            ListTag bounds = t.getList("bounds", Tag.TAG_COMPOUND);
            for (int i = 0; i < bounds.size(); i++) {
                BoundEntry e = BoundEntry.load(bounds.getCompound(i));
                if (e != null && e.shipId > 0 && p.findBound(e.shipId) == null
                        && p.boundShips.size() < ShipYardConfig.MAX_BOUND_SHIPS) {
                    p.boundShips.add(e);
                }
            }
        }
        if (p.boundShips.isEmpty()) {
            long legacy = t.getLong("bound");
            if (legacy > 0) {
                BoundEntry e = new BoundEntry();
                e.shipId = legacy;
                e.sinceMs = t.getLong("boundSince");
                p.boundShips.add(e);
            }
        }
        p.syncLegacy();
        ListTag partners = t.getList("partners", Tag.TAG_INT_ARRAY);
        for (int i = 0; i < partners.size(); i++) {
            try {
                p.partners.add(NbtUtils.loadUUID(partners.get(i)));
            } catch (Exception ignored) {}
        }
        ListTag vault = t.getList("vault", Tag.TAG_COMPOUND);
        for (int i = 0; i < vault.size(); i++) {
            StoredShipRecord s = StoredShipRecord.load(vault.getCompound(i));
            if (s != null) p.vault.add(s);
        }
        long now = System.currentTimeMillis();
        ListTag audit = t.getList("audit", Tag.TAG_COMPOUND);
        for (int i = 0; i < audit.size(); i++) {
            YardAuditEntry e = YardAuditEntry.load(audit.getCompound(i));
            if (e != null && !e.expired(now)) p.audit.add(e);
        }
        if (t.contains("insurance", Tag.TAG_COMPOUND)) {
            HullInsurancePolicy pol = HullInsurancePolicy.load(t.getCompound("insurance"));
            if (pol != null && pol.isActive(now)) p.insurance = pol;
        }
        return p;
    }

    /** 世界上的一艘绑定船 + 上次已知坐标（未加载时用来强制加载/传送） */
    public static final class BoundEntry {
        public long shipId;
        public long sinceMs;
        public String lastName = "";
        public String lastDim = "";
        public double lastX;
        public double lastY;
        public double lastZ;
        /** 出库来源保管记录；旧绑定缺省为空。 */
        public UUID originStorageId;

        public CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putLong("id", shipId);
            t.putLong("since", sinceMs);
            if (lastName != null && !lastName.isEmpty()) t.putString("name", lastName);
            if (lastDim != null && !lastDim.isEmpty()) t.putString("dim", lastDim);
            t.putDouble("x", lastX);
            t.putDouble("y", lastY);
            t.putDouble("z", lastZ);
            if (originStorageId != null
                    && (originStorageId.getMostSignificantBits() != 0 || originStorageId.getLeastSignificantBits() != 0)) {
                t.putUUID("orig", originStorageId);
            }
            return t;
        }

        public static BoundEntry load(CompoundTag t) {
            if (t == null) return null;
            long id = t.getLong("id");
            if (id <= 0) return null;
            BoundEntry e = new BoundEntry();
            e.shipId = id;
            e.sinceMs = t.getLong("since");
            e.lastName = t.getString("name");
            e.lastDim = t.getString("dim");
            e.lastX = t.getDouble("x");
            e.lastY = t.getDouble("y");
            e.lastZ = t.getDouble("z");
            if (t.hasUUID("orig")) e.originStorageId = t.getUUID("orig");
            return e;
        }
    }
}
