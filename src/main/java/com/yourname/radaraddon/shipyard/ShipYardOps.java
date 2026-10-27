package com.yourname.radaraddon.shipyard;

import com.yourname.radaraddon.arena.ArenaOps;
import com.yourname.radaraddon.blueprint.BlueprintSchematicNotes;
import com.yourname.radaraddon.blueprint.AircraftBlueprint;
import com.yourname.radaraddon.blueprint.BlueprintControlCraft;
import com.yourname.radaraddon.blueprint.BlueprintInventoryStrip;
import com.yourname.radaraddon.blueprint.BlueprintIO;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VS2ShipOps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;
import java.util.UUID;

public final class ShipYardOps {

    private static final SimpleDateFormat FMT = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT);
    static {
        FMT.setTimeZone(TimeZone.getDefault());
    }

    /** 本次运行内删船失败/捕获失败的船：自动回收跳过，避免每 10 秒重复捕获、追加备份。停服清空。 */
    private static final Set<Long> RECLAIM_FAILED = java.util.concurrent.ConcurrentHashMap.newKeySet();

    private ShipYardOps() {}

    /** 服务端停止时清空运行期状态（船 ID 只在本世界有效）。 */
    public static void clearRuntime() {
        RECLAIM_FAILED.clear();
    }

    public static String formatTime(long ms) {
        synchronized (FMT) {
            return FMT.format(new Date(ms));
        }
    }

    /** 组装 /myship GUI 快照（服务端） */
    public static ShipYardSnapshot buildSnapshot(ServerPlayer player) {
        ShipYardSavedData data = ShipYardSavedData.get(player.server);
        PlayerYardProfile prof = data.profile(player.getUUID());
        touchOnline(player);
        healBinding(player.server, data, prof);
        long now = System.currentTimeMillis();

        ShipYardSnapshot s = new ShipYardSnapshot();
        s.playerName = player.getGameProfile().getName();
        s.slotCap = prof.slotCap();
        s.vaultUsed = prof.vaultUsed();
        s.boundShipId = prof.primaryBoundId();
        s.cooldownLeftMs = player.hasPermissions(2) ? 0 : prof.cooldownLeftMs(now);
        s.pendingBalance = prof.pendingBalance;
        s.invCheque = ChequeCurrency.balanceInInventory(player.getInventory());
        s.admin = player.hasPermissions(3);
        s.boundSinceMs = prof.boundSinceMs;
        fillBoundStatus(s, player.server, prof);
        if (prof.insurance != null && !prof.insurance.isActive(now)) {
            prof.insurance = null;
            data.setDirty();
        }
        HullInsurancePolicy pol = prof.insurance;
        if (pol != null && pol.isActive(now)) {
            s.hasInsurance = true;
            s.insuranceName = pol.shipName == null ? "" : pol.shipName;
            s.insuranceBlocks = pol.blocks;
            s.insurancePremium = pol.premium;
            s.insuranceExpiresAt = pol.expiresAtMs;
            s.insuranceClaimsLeft = pol.claimsLeft;
        }

        for (UUID u : prof.partners) {
            s.partners.add(resolvePlayerName(data, u, player.server));
        }
        for (UUID ownerId : data.accessibleVaultOwners(player.getUUID())) {
            if (ownerId.equals(player.getUUID())) continue;
            s.joinedShares.add(resolvePlayerName(data, ownerId, player.server));
        }

        int fullPreviewLeft = 8;
        for (UUID ownerId : data.accessibleVaultOwners(player.getUUID())) {
            PlayerYardProfile vault = data.profile(ownerId);
            String on = vault.lastKnownName.isEmpty() ? "?" : vault.lastKnownName;
            for (StoredShipRecord r : vault.vault) {
                boolean full = fullPreviewLeft > 0;
                if (full) fullPreviewLeft--;
                ShipYardPreviewData pv = full
                        ? ShipYardPreviewData.of(r.blueprint)
                        : ShipYardPreviewData.metaOnly(r.blueprint);
                int sx = r.blueprint == null ? 0 : r.blueprint.sizeX;
                int sy = r.blueprint == null ? 0 : r.blueprint.sizeY;
                int sz = r.blueprint == null ? 0 : r.blueprint.sizeZ;
                s.vault.add(new ShipYardSnapshot.VaultMeta(r.storageId, r.displayName,
                        r.blueprint == null ? 0 : r.blueprint.blockCount, r.listed, on,
                        sx, sy, sz, pv.analysis,
                        pv.top, pv.side, pv.front, pv.back,
                        pv.topElev, pv.sideElev, pv.topLayer, pv.sideLayer, pv.notes));
            }
        }

        for (MarketListing m : data.market) {
            PlayerYardProfile seller = data.profiles.get(m.sellerId);
            StoredShipRecord rec = seller == null ? null : seller.findVault(m.storageId);
            AircraftBlueprint bp = rec == null ? null : rec.blueprint;
            ShipYardPreviewData pv = ShipYardPreviewData.metaOnly(bp);
            int blocks = bp == null ? 0 : bp.blockCount;
            int sx = bp == null ? 0 : bp.sizeX;
            int sy = bp == null ? 0 : bp.sizeY;
            int sz = bp == null ? 0 : bp.sizeZ;
            s.market.add(new ShipYardSnapshot.MarketMeta(m.listingId, m.storageId, m.title, m.description,
                    m.price, m.sellerName, m.expiresAtMs(), sx, sy, sz, pv.analysis,
                    pv.top, pv.side, pv.front, pv.back,
                    pv.topElev, pv.sideElev, pv.topLayer, pv.sideLayer, blocks, pv.notes));
        }

        long pruneNow = System.currentTimeMillis();
        prof.audit.removeIf(e -> e.expired(pruneNow));
        int auditN = Math.min(32, prof.audit.size());
        for (int i = 0; i < auditN; i++) s.audit.add(prof.audit.get(i));
        DesignBureauOps.fillSnapshot(s, player, data);
        return s;
    }

    private static void fillBoundStatus(ShipYardSnapshot s, MinecraftServer server, PlayerYardProfile prof) {
        s.boundLoaded = false;
        s.boundShipName = "";
        s.boundDim = "";
        s.boundX = s.boundY = s.boundZ = 0;
        s.boundSizeX = s.boundSizeY = s.boundSizeZ = 0;
        s.boundShips.clear();
        if (prof == null || server == null) return;
        boolean dirty = false;
        for (PlayerYardProfile.BoundEntry e : prof.boundShips) {
            if (e == null || e.shipId <= 0) continue;
            ShipYardSnapshot.BoundMeta meta = snapshotOneBound(server, e);
            s.boundShips.add(meta);
            if (meta.loaded()) {
                e.lastName = meta.name();
                e.lastDim = meta.dim();
                e.lastX = meta.x();
                e.lastY = meta.y();
                e.lastZ = meta.z();
                dirty = true;
            }
        }
        if (dirty) {
            ShipYardSavedData data = ShipYardSavedData.get(server);
            if (data != null) data.setDirty();
        }
        if (!s.boundShips.isEmpty()) {
            ShipYardSnapshot.BoundMeta f = s.boundShips.get(0);
            s.boundShipId = f.shipId();
            s.boundLoaded = f.loaded();
            s.boundShipName = f.name();
            s.boundDim = f.dim();
            s.boundX = f.x();
            s.boundY = f.y();
            s.boundZ = f.z();
            s.boundSizeX = f.sizeX();
            s.boundSizeY = f.sizeY();
            s.boundSizeZ = f.sizeZ();
            s.boundSinceMs = f.sinceMs();
        } else {
            s.boundShipId = 0;
        }
        prof.syncLegacy();
    }

    private static ShipYardSnapshot.BoundMeta snapshotOneBound(MinecraftServer server,
                                                              PlayerYardProfile.BoundEntry e) {
        String name = e.lastName == null || e.lastName.isBlank() ? ("#" + e.shipId) : e.lastName;
        String dim = e.lastDim == null ? "" : e.lastDim;
        double x = e.lastX, y = e.lastY, z = e.lastZ;
        int sx = 0, sy = 0, sz = 0;
        boolean loaded = false;
        VS2ShipOps.LocatedShip loc = VS2ShipOps.findOnServer(server, e.shipId);
        if (loc != null) {
            loaded = true;
            String slug = VS2ReflectionHelper.getShipSlug(loc.ship);
            if (slug != null && !slug.isBlank()) name = slug;
            dim = loc.level.dimension().location().toString();
            Vec3 pos = VS2ReflectionHelper.getShipPos(loc.ship);
            if (pos != null && VS2ShipOps.isReasonableWorldPos(pos)) {
                x = pos.x;
                y = pos.y;
                z = pos.z;
            }
            AABB box = VS2ReflectionHelper.getShipAABB(loc.ship);
            if (box != null) {
                sx = Math.max(1, (int) Math.ceil(box.getXsize()));
                sy = Math.max(1, (int) Math.ceil(box.getYsize()));
                sz = Math.max(1, (int) Math.ceil(box.getZsize()));
            }
        }
        return new ShipYardSnapshot.BoundMeta(e.shipId, name, loaded, dim, x, y, z, sx, sy, sz, e.sinceMs);
    }

    /**
     * 修复 bound 列表与 worldClaims 不同步：
     * - 有绑定无认领 → 补回认领
     * - 绑定被别人占 → 从列表拿掉
     * - 自己的认领不在列表里 → 补进绑定（最多 2 艘）
     * - 不再把第 2 艘认领当幽灵清掉
     */
    static void healBinding(MinecraftServer server, ShipYardSavedData data, PlayerYardProfile prof) {
        if (data == null || prof == null || prof.playerId == null) return;
        boolean dirty = false;
        java.util.ArrayList<Long> owned = new java.util.ArrayList<>();
        for (java.util.Map.Entry<Long, UUID> e : data.worldClaims.entrySet()) {
            if (e.getValue() != null && e.getValue().equals(prof.playerId)) {
                owned.add(e.getKey());
            }
        }

        java.util.Iterator<PlayerYardProfile.BoundEntry> it = prof.boundShips.iterator();
        while (it.hasNext()) {
            PlayerYardProfile.BoundEntry be = it.next();
            if (be == null || be.shipId <= 0) {
                it.remove();
                dirty = true;
                continue;
            }
            UUID claim = data.worldClaims.get(be.shipId);
            if (claim == null) {
                data.worldClaims.put(be.shipId, prof.playerId);
                dirty = true;
            } else if (!claim.equals(prof.playerId)) {
                it.remove();
                dirty = true;
            }
        }

        for (Long id : owned) {
            if (id == null || id <= 0) continue;
            if (prof.findBound(id) != null) continue;
            if (!prof.canBindMore()) break;
            prof.addBound(id);
            dirty = true;
        }

        if (prof.boundShips.isEmpty() && !owned.isEmpty()) {
            for (Long id : owned) {
                if (id == null || id <= 0) continue;
                if (!prof.canBindMore()) break;
                prof.addBound(id);
                dirty = true;
            }
        }
        prof.syncLegacy();
        if (dirty) data.setDirty();
    }

    /** 世界上仍被玩家绑定/认领的船（含绑定 ID 与认领表不一致的情况） */
    static boolean isPlayerBoundShip(ShipYardSavedData data, long shipId) {
        if (data == null || shipId <= 0) return false;
        if (data.worldClaims.containsKey(shipId)) return true;
        for (PlayerYardProfile p : data.profiles.values()) {
            if (p != null && p.isBound(shipId)) return true;
        }
        return false;
    }

    public static long parseShipId(String text) {
        if (text == null || text.isBlank()) return 0L;
        try {
            return Long.parseLong(text.trim().replace("#", ""));
        } catch (Exception e) {
            return 0L;
        }
    }

    static void unbindFromAll(ShipYardSavedData data, long shipId) {
        if (data == null || shipId <= 0) return;
        data.worldClaims.remove(shipId);
        for (PlayerYardProfile p : data.profiles.values()) {
            if (p != null) p.removeBound(shipId);
        }
    }

    /** 任一玩家保管库（含市场挂牌中的记录）是否仍有该保管记录。 */
    private static boolean anyVaultHolds(ShipYardSavedData data, UUID storageId) {
        if (data == null || storageId == null) return false;
        for (PlayerYardProfile p : data.profiles.values()) {
            if (p != null && p.findVault(storageId) != null) return true;
        }
        return false;
    }

    /**
     * 保单船离开世界（入库/进回收站）或被解绑：newStorageId 非空时改链到新保管记录，
     * 否则只脱钩；之后需重新出库才可能理赔。
     */
    private static void insuranceShipStored(ShipYardSavedData data, long shipId, UUID newStorageId) {
        if (data == null || shipId <= 0) return;
        for (PlayerYardProfile p : data.profiles.values()) {
            HullInsurancePolicy pol = p == null ? null : p.insurance;
            if (pol == null || pol.liveShipId != shipId) continue;
            if (newStorageId != null) pol.sourceStorageId = newStorageId;
            pol.liveShipId = 0;
            data.setDirty();
        }
    }

    private static boolean shipExistsAnywhere(MinecraftServer server, long shipId) {
        if (server == null || shipId <= 0) return false;
        for (ServerLevel level : server.getAllLevels()) {
            if (VS2ReflectionHelper.getShipById(level, shipId) != null) return true;
        }
        return false;
    }

    /** AI / 系统船：名字以 ai_ 或 ai- 开头则永不自动进回收站 */
    public static boolean isAiOrSystemShip(Object ship) {
        if (ship == null) return false;
        String slug = VS2ReflectionHelper.getShipSlug(ship);
        return isAiOrSystemShipName(slug);
    }

    public static boolean isAiOrSystemShipName(String name) {
        if (name == null || name.isBlank()) return false;
        String s = name.trim().toLowerCase(Locale.ROOT);
        return s.startsWith("ai_") || s.startsWith("ai-") || s.matches("ai\\d+.*");
    }

    public static String sanitizeShipName(String raw) {
        if (raw == null) return "";
        String n = raw.trim().replace('\n', ' ').replace('\r', ' ');
        if (n.length() > ShipYardConfig.MAX_SHIP_NAME) {
            n = n.substring(0, ShipYardConfig.MAX_SHIP_NAME);
        }
        return n;
    }

    private static void audit(PlayerYardProfile prof, String action, String detail, String actor) {
        if (prof == null) return;
        prof.appendAudit(YardAuditEntry.of(action, detail, actor));
    }

    public static void touchOnline(ServerPlayer player) {
        ShipYardSavedData data = ShipYardSavedData.get(player.server);
        PlayerYardProfile p = data.profile(player.getUUID());
        p.lastKnownName = player.getGameProfile().getName();
        p.lastSeenMs = System.currentTimeMillis();
        data.setDirty();
    }

    public static String saveSchematicNotes(ServerPlayer player, UUID storageId, byte[] notesBytes) {
        if (storageId == null || (storageId.getMostSignificantBits() == 0 && storageId.getLeastSignificantBits() == 0)) {
            return "§c无效船只";
        }
        ShipYardSavedData data = ShipYardSavedData.get(player.server);
        touchOnline(player);
        for (UUID ownerId : data.accessibleVaultOwners(player.getUUID())) {
            PlayerYardProfile vault = data.profile(ownerId);
            StoredShipRecord rec = vault.findVault(storageId);
            if (rec == null || rec.blueprint == null) continue;
            rec.blueprint.notes = BlueprintSchematicNotes.fromCompressedBytes(notesBytes);
            data.setDirty();
            return "§a图纸笔记已保存";
        }
        return "§c无权编辑该船笔记";
    }

    /** 可访问蓝图的真剖面（保管/市场/回收站）。 */
    public static byte[][] renderSchematicSection(ServerPlayer player, UUID storageId, int axis, int pos) {
        AircraftBlueprint bp = findAccessibleBlueprint(player, storageId);
        if (bp == null) return new byte[][]{new byte[0], new byte[0]};
        return bp.renderTrueSection(axis, pos);
    }

    public static AircraftBlueprint findAccessibleBlueprint(ServerPlayer player, UUID storageId) {
        if (player == null || storageId == null) return null;
        if (storageId.getMostSignificantBits() == 0 && storageId.getLeastSignificantBits() == 0) return null;
        ShipYardSavedData data = ShipYardSavedData.get(player.server);
        for (UUID ownerId : data.accessibleVaultOwners(player.getUUID())) {
            PlayerYardProfile vault = data.profile(ownerId);
            StoredShipRecord rec = vault.findVault(storageId);
            if (rec != null && rec.blueprint != null) return rec.blueprint;
        }
        for (MarketListing m : data.market) {
            if (m == null || !storageId.equals(m.storageId)) continue;
            PlayerYardProfile seller = data.profile(m.sellerId);
            StoredShipRecord rec = seller == null ? null : seller.findVault(m.storageId);
            if (rec != null && rec.blueprint != null) return rec.blueprint;
        }
        for (UnclaimedShipRecord u : data.unclaimed) {
            if (u != null && storageId.equals(u.id) && u.blueprint != null) return u.blueprint;
        }
        DesignCatalogEntry cat = data.findCatalog(storageId);
        if (cat != null && cat.blueprint != null) return cat.blueprint;
        return null;
    }

    /** 与 {@link #findAccessibleBlueprint} 同权限范围的显示名。 */
    public static String findAccessibleTitle(ServerPlayer player, UUID storageId) {
        if (player == null || storageId == null) return "船只";
        if (storageId.getMostSignificantBits() == 0 && storageId.getLeastSignificantBits() == 0) return "船只";
        ShipYardSavedData data = ShipYardSavedData.get(player.server);
        for (UUID ownerId : data.accessibleVaultOwners(player.getUUID())) {
            PlayerYardProfile vault = data.profile(ownerId);
            StoredShipRecord rec = vault.findVault(storageId);
            if (rec != null) {
                String t = rec.displayName;
                if (t != null && !t.isBlank()) return t;
            }
        }
        for (MarketListing m : data.market) {
            if (m == null || !storageId.equals(m.storageId)) continue;
            if (m.title != null && !m.title.isBlank()) return m.title;
        }
        for (UnclaimedShipRecord u : data.unclaimed) {
            if (u != null && storageId.equals(u.id)) {
                if (u.formerOwnerName != null && !u.formerOwnerName.isBlank()) {
                    return u.formerOwnerName + " 的船";
                }
                return "无人认领船";
            }
        }
        return "船只";
    }

    public static String claimNearest(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        ShipYardSavedData data = ShipYardSavedData.get(player.server);
        PlayerYardProfile prof = data.profile(player.getUUID());
        touchOnline(player);
        healBinding(player.server, data, prof);

        if (!prof.canBindMore()) {
            return "§c已绑定 " + prof.boundCount() + "/" + ShipYardConfig.MAX_BOUND_SHIPS
                    + " 艘，请先解绑或入库一艘";
        }

        Object best = null;
        double bestD = Double.MAX_VALUE;
        boolean unclaimedTooFar = false;
        double maxD2 = ShipYardConfig.CLAIM_MAX_HORIZONTAL_BLOCKS
                * ShipYardConfig.CLAIM_MAX_HORIZONTAL_BLOCKS;
        long now = System.currentTimeMillis();
        boolean op = player.hasPermissions(2);
        Set<Long> ccCompanions = null;
        for (Object ship : VS2ReflectionHelper.getAllShips(level)) {
            long id = VS2ReflectionHelper.getShipId(ship);
            if (id <= 0) continue;
            if (isAiOrSystemShip(ship)) continue;
            if (data.worldClaims.containsKey(id)) continue;
            // 与自动回收同口径：豁免船、TAOV 注册船、控制学附属船都不算无主船
            if (data.isShipReclaimProtected(id, now)) continue;
            if (isPlayerBoundShip(data, id)) continue;
            if (!op && com.yourname.radaraddon.blueprint.BlueprintTaovShipRegistry.isHarborRegistered(player.server, id)) {
                continue;
            }
            if (ccCompanions == null) {
                ccCompanions = BlueprintControlCraft.collectAllReferencedCompanionIds(player.server);
            }
            if (ccCompanions.contains(id)) continue;
            Vec3 pos = VS2ReflectionHelper.getShipPos(ship);
            if (pos == null) continue;
            double dx = player.getX() - pos.x;
            double dz = player.getZ() - pos.z;
            double d2 = dx * dx + dz * dz;
            if (d2 > maxD2) {
                unclaimedTooFar = true;
                continue;
            }
            if (d2 < bestD) {
                bestD = d2;
                best = ship;
            }
        }
        if (best == null) {
            return unclaimedTooFar
                    ? "§c最近的无主船过远（需在 " + (int) ShipYardConfig.CLAIM_MAX_HORIZONTAL_BLOCKS + " 格内）"
                    : "§c附近没有可认领的无主船";
        }
        long id = VS2ReflectionHelper.getShipId(best);
        data.worldClaims.put(id, player.getUUID());
        data.unclaimedSeenSince.remove(id);
        prof.addBound(id);
        data.setDirty();
        String name = VS2ReflectionHelper.getShipSlug(best);
        audit(prof, "认领", "#" + id + (name == null || name.isBlank() ? "" : " " + name),
                player.getGameProfile().getName());
        return "§a已认领 #" + id + (name == null ? "" : " " + name);
    }

    public static String unbind(ServerPlayer player, boolean abandonToUnclaimed) {
        return unbind(player, 0L, abandonToUnclaimed);
    }

    public static String unbind(ServerPlayer player, long shipId, boolean abandonToUnclaimed) {
        ShipYardSavedData data = ShipYardSavedData.get(player.server);
        PlayerYardProfile prof = data.profile(player.getUUID());
        touchOnline(player);
        healBinding(player.server, data, prof);
        if (prof.boundCount() == 0) {
            boolean removed = data.worldClaims.entrySet().removeIf(
                    e -> e.getValue() != null && e.getValue().equals(player.getUUID()));
            if (removed) {
                data.setDirty();
                return "§e已清理残留认领（无绑定船）";
            }
            return "§c当前没有绑定的船";
        }
        long id = shipId;
        if (id <= 0) id = prof.primaryBoundId();
        if (!prof.isBound(id)) {
            return "§c未绑定船 #" + id;
        }
        data.worldClaims.remove(id);
        prof.removeBound(id);
        // 船还在世界上却解绑：保单脱钩（防止解绑/放弃后再理赔多一艘）；船已毁则保留可理赔
        if (shipExistsAnywhere(player.server, id)) insuranceShipStored(data, id, null);
        audit(prof, "解绑", "#" + id + (abandonToUnclaimed ? "（放弃回收）" : ""),
                player.getGameProfile().getName());
        data.setDirty();
        if (abandonToUnclaimed) {
            VS2ShipOps.LocatedShip loc = VS2ShipOps.findOnServer(player.server, id);
            if (loc != null) {
                reclaimWorldShip(player.server, loc.level, loc.ship, "玩家解绑放弃",
                        player.getUUID(), player.getGameProfile().getName());
            }
        }
        return "§e已解除绑定 #" + id + "（世界 " + prof.boundCount() + "/"
                + ShipYardConfig.MAX_BOUND_SHIPS + "）";
    }

    public static String addPartner(ServerPlayer player, String otherName) {
        ShipYardSavedData data = ShipYardSavedData.get(player.server);
        PlayerYardProfile prof = data.profile(player.getUUID());
        touchOnline(player);
        if (!prof.canAddPartner()) return "§c共享组已满（最多 4 人）";
        ServerPlayer other = player.server.getPlayerList().getPlayerByName(otherName);
        if (other == null) return "§c玩家不在线: " + otherName;
        if (other.getUUID().equals(player.getUUID())) return "§c不能共享给自己";
        if (prof.partners.contains(other.getUUID())) return "§e已在共享列表中";
        prof.partners.add(other.getUUID());
        data.profile(other.getUUID()).lastKnownName = other.getGameProfile().getName();
        data.setDirty();
        return "§a已共享给 " + otherName + " · 组槽 " + prof.slotCap();
    }

    public static String removePartner(ServerPlayer player, String otherName) {
        ShipYardSavedData data = ShipYardSavedData.get(player.server);
        PlayerYardProfile prof = data.profile(player.getUUID());
        touchOnline(player);
        UUID remove = findPartnerUuidByName(data, prof, otherName, player.server);
        if (remove == null) return "§c共享列表中没有: " + otherName;
        String err = tryShrinkPartners(prof, remove);
        if (err != null) return err;
        data.setDirty();
        ServerPlayer other = player.server.getPlayerList().getPlayer(remove);
        if (other != null) {
            other.displayClientMessage(Component.literal(
                    "§e你已被 " + player.getGameProfile().getName() + " 移出共享组"), false);
        }
        return "§e已移除共享 " + otherName + " · 组槽 " + prof.slotCap();
    }

    /**
     * 被共享者主动退出别人的共享组。
     * @param ownerName 共享主人名（在线名或 lastKnownName）
     */
    public static String leaveShare(ServerPlayer player, String ownerName) {
        ShipYardSavedData data = ShipYardSavedData.get(player.server);
        touchOnline(player);
        if (ownerName == null || ownerName.isBlank()) return "§c请指定要退出的共享主人名";

        PlayerYardProfile owner = null;
        for (PlayerYardProfile p : data.profiles.values()) {
            if (!p.partners.contains(player.getUUID())) continue;
            if (ownerName.equalsIgnoreCase(resolvePlayerName(data, p.playerId, player.server))) {
                owner = p;
                break;
            }
        }
        if (owner == null) return "§c你不在该玩家的共享组中: " + ownerName;

        String err = tryShrinkPartners(owner, player.getUUID());
        if (err != null) {
            return "§c主人保管库过满，无法退出，请联系主人先取出船只";
        }
        data.setDirty();

        String ownerDisp = resolvePlayerName(data, owner.playerId, player.server);
        ServerPlayer ownerOnline = player.server.getPlayerList().getPlayer(owner.playerId);
        if (ownerOnline != null) {
            ownerOnline.displayClientMessage(Component.literal(
                    "§e" + player.getGameProfile().getName() + " 已退出你的共享组 · 组槽 "
                            + owner.slotCap()), false);
        }
        return "§e已退出 " + ownerDisp + " 的共享组";
    }

    /** 从主人组中移除一人；槽位不足则失败并返回错误文案 */
    private static String tryShrinkPartners(PlayerYardProfile owner, UUID remove) {
        if (!owner.partners.contains(remove)) return "§c不在共享列表中";
        int newCap = ShipYardConfig.slotCap(1 + owner.partners.size() - 1);
        if (owner.vaultUsed() > newCap) {
            return "§c保管船过多，请先取出或放弃多余船只";
        }
        owner.partners.remove(remove);
        return null;
    }

    private static UUID findPartnerUuidByName(ShipYardSavedData data, PlayerYardProfile prof,
                                             String otherName, MinecraftServer server) {
        for (UUID u : prof.partners) {
            if (otherName.equalsIgnoreCase(resolvePlayerName(data, u, server))) return u;
        }
        return null;
    }

    static String resolvePlayerName(ShipYardSavedData data, UUID id, MinecraftServer server) {
        ServerPlayer online = server.getPlayerList().getPlayer(id);
        if (online != null) return online.getGameProfile().getName();
        PlayerYardProfile op = data.profiles.get(id);
        if (op != null && op.lastKnownName != null && !op.lastKnownName.isEmpty()) {
            return op.lastKnownName;
        }
        return id.toString().substring(0, 8);
    }

    /** 入库：无视距离，完整存物品 */
    public static String store(ServerPlayer player) {
        return store(player, 0L);
    }

    public static String store(ServerPlayer player, long wantShipId) {
        ShipYardSavedData data = ShipYardSavedData.get(player.server);
        PlayerYardProfile actor = data.profile(player.getUUID());
        touchOnline(player);
        healBinding(player.server, data, actor);

        UUID vaultOwner = null;
        long shipId = 0;
        if (wantShipId > 0) {
            if (actor.isBound(wantShipId)
                    && data.worldClaims.get(wantShipId) != null
                    && data.worldClaims.get(wantShipId).equals(player.getUUID())) {
                vaultOwner = player.getUUID();
                shipId = wantShipId;
            } else {
                for (PlayerYardProfile ownerProf : data.profiles.values()) {
                    if (!ownerProf.partners.contains(player.getUUID())) continue;
                    if (!ownerProf.isBound(wantShipId)) continue;
                    UUID claim = data.worldClaims.get(wantShipId);
                    if (claim != null && claim.equals(ownerProf.playerId)) {
                        vaultOwner = ownerProf.playerId;
                        shipId = wantShipId;
                        break;
                    }
                }
            }
            if (shipId == 0) return "§c未绑定船 #" + wantShipId + "，无法入库";
        } else if (!actor.boundShips.isEmpty()) {
            shipId = pickBoundInLevel(actor, player.server, player.serverLevel());
            vaultOwner = player.getUUID();
        } else {
            for (PlayerYardProfile ownerProf : data.profiles.values()) {
                if (!ownerProf.partners.contains(player.getUUID())) continue;
                if (ownerProf.boundCount() == 0) continue;
                shipId = pickBoundInLevel(ownerProf, player.server, player.serverLevel());
                if (shipId == 0) shipId = ownerProf.primaryBoundId();
                UUID claim = data.worldClaims.get(shipId);
                if (claim != null && claim.equals(ownerProf.playerId)) {
                    vaultOwner = ownerProf.playerId;
                    break;
                }
            }
        }
        if (vaultOwner == null || shipId == 0) return "§c没有可入库的绑定船";

        PlayerYardProfile vault = data.profile(vaultOwner);
        if (vault.vaultUsed() >= vault.slotCap()) {
            return "§c保管库已满（组槽 " + vault.slotCap() + "）";
        }

        VS2ShipOps.LocatedShip loc = VS2ShipOps.findOnServer(player.server, shipId);
        if (loc == null) {
            PlayerYardProfile.BoundEntry be = actor.findBound(shipId);
            if (be == null) be = vault.findBound(shipId);
            if (be != null && be.lastDim != null && !be.lastDim.isBlank()) {
                ServerLevel hint = VS2ShipOps.levelByDim(player.server, be.lastDim);
                if (hint != null) {
                    VS2ShipOps.forceLoadAround(hint, be.lastX, be.lastZ, 3);
                    loc = VS2ShipOps.findOnServer(player.server, shipId);
                }
            }
        }
        if (loc == null) return "§c绑定船未加载，靠近该船或先「去船上」再入库";

        Object ship = loc.ship;
        ServerLevel level = loc.level;

        String slug = VS2ReflectionHelper.getShipSlug(ship);
        AABB worldBoxBefore = VS2ReflectionHelper.getShipAABB(ship);
        Set<UUID> itemsBefore = snapshotItemEntities(level, worldBoxBefore);

        AircraftBlueprint bp = null;
        ShipYardCaptureGuard.begin();
        try {
            bp = FullShipIO.captureKeepItems(level, ship, slug == null ? ("#" + shipId) : slug);
            if (bp == null) {
                return "§c捕获失败（空船或船坞 AABB 无效）。详见服务端日志 [FullShipIO]";
            }

            BlueprintControlCraft.deleteCompanionShips(level, bp.companions);
            if (!VS2ShipOps.deleteShip(level, ship)) {
                if (shipExistsAnywhere(player.server, shipId)) {
                    // 原船仍在：写备份就是复制一艘
                    com.yourname.radaraddon.RadarAddonMod.LOGGER.error(
                            "[ShipYard] store: delete ship #{} failed, original still exists; no backup written", shipId);
                    return "§c删除原船失败，船仍在世界中，未入库（详见服务端日志）";
                }
                StoredShipRecord backup = new StoredShipRecord(UUID.randomUUID(), vaultOwner, bp.name + "·删船失败备份", bp);
                vault.vault.add(backup);
                data.setDirty();
                return "§c删除原船失败，已将蓝图备份入库（" + backup.displayName + "）";
            }
            com.yourname.radaraddon.blueprint.BlueprintTaovShipRegistry.remove(level, shipId);
        } finally {
            ShipYardCaptureGuard.end();
            removeNewItemEntities(level, worldBoxBefore, itemsBefore);
        }

        StoredShipRecord rec = new StoredShipRecord(UUID.randomUUID(), vaultOwner, bp.name, bp);
        vault.vault.add(rec);
        insuranceShipStored(data, shipId, rec.storageId);
        data.worldClaims.remove(shipId);
        data.unclaimedSeenSince.remove(shipId);
        vault.removeBound(shipId);
        actor.removeBound(shipId);
        audit(vault, "入库", bp.name + "（" + bp.blockCount + "块）",
                player.getGameProfile().getName());
        if (!vault.playerId.equals(player.getUUID())) {
            audit(actor, "入库", "→" + vault.lastKnownName + " 库 · " + bp.name,
                    player.getGameProfile().getName());
        }
        data.setDirty();
        return "§a已入库 " + bp.name + "（" + bp.blockCount + " 块）→ " + vault.lastKnownName
                + " 库 · 世界 " + vault.boundCount() + "/" + ShipYardConfig.MAX_BOUND_SHIPS
                + " 保管 " + vault.vaultUsed() + "/" + vault.slotCap();
    }

    private static long pickBoundInLevel(PlayerYardProfile prof, MinecraftServer server, ServerLevel prefer) {
        if (prof == null || prof.boundShips.isEmpty()) return 0L;
        if (prefer != null) {
            for (PlayerYardProfile.BoundEntry e : prof.boundShips) {
                if (e == null || e.shipId <= 0) continue;
                if (VS2ReflectionHelper.getShipById(prefer, e.shipId) != null) return e.shipId;
            }
        }
        if (server != null) {
            for (PlayerYardProfile.BoundEntry e : prof.boundShips) {
                if (e == null || e.shipId <= 0) continue;
                if (VS2ShipOps.findOnServer(server, e.shipId) != null) return e.shipId;
            }
        }
        return prof.primaryBoundId();
    }

    /** 出库：头顶+30；保持绑定给库主人 */
    public static String retrieve(ServerPlayer player, UUID storageId) {
        if (storageId == null || storageId.getMostSignificantBits() == 0 && storageId.getLeastSignificantBits() == 0) {
            return "§c无效的保管 ID";
        }
        ShipYardSavedData data = ShipYardSavedData.get(player.server);
        PlayerYardProfile actor = data.profile(player.getUUID());
        touchOnline(player);
        long now = System.currentTimeMillis();
        if (!player.hasPermissions(2) && actor.onCooldown(now)) {
            return "§c出库冷却中，剩余 " + (actor.cooldownLeftMs(now) / 1000) + " 秒";
        }

        StoredShipRecord rec = null;
        PlayerYardProfile vault = null;
        for (UUID ownerId : data.accessibleVaultOwners(player.getUUID())) {
            PlayerYardProfile p = data.profile(ownerId);
            StoredShipRecord s = p.findVault(storageId);
            if (s != null) {
                rec = s;
                vault = p;
                break;
            }
        }
        if (rec == null || vault == null) return "§c找不到该保管船";
        if (rec.listed) return "§c该船正在市场上架，请先下架";

        // 出库后占用一个世界绑定名额
        if (!vault.canBindMore()) {
            return "§c世界绑定已满（" + vault.boundCount() + "/" + ShipYardConfig.MAX_BOUND_SHIPS
                    + "），请先入库或解绑一艘再出库";
        }

        // 先放出再删库：避免放出中途崩溃导致蓝图永久丢失
        ServerLevel level = player.serverLevel();
        BlockPos origin = FullShipIO.originAbovePlayer(player.position(), rec.blueprint, level);
        Object ship = FullShipIO.deployKeepItems(level, rec.blueprint, origin, Rotation.NONE);
        if (ship == null) return "§c放出失败（组装失败）。船仍在库中，详见日志 [FullShipIO]";

        UUID sid = rec.storageId;
        boolean removed = vault.vault.removeIf(r -> r.storageId.equals(sid));
        if (!removed) {
            for (UUID ownerId : data.accessibleVaultOwners(player.getUUID())) {
                removed |= data.profile(ownerId).vault.removeIf(r -> r.storageId.equals(sid));
            }
        }
        // 放出已成功但库条目异常：仍绑定，避免重复召唤靠 remove 结果
        if (!removed) {
            System.err.println("[ShipYard] retrieve: ship deployed but vault entry missing id=" + sid);
        }

        long newId = VS2ReflectionHelper.getShipId(ship);
        HullInsurancePolicy insured = vault.insurance;
        if (insured != null && sid.equals(insured.sourceStorageId)) {
            insured.liveShipId = newId;
        }
        String name = rec.displayName;
        if ((name == null || name.isBlank()) && rec.blueprint != null) name = rec.blueprint.name;
        if (name != null && !name.isBlank()) {
            VS2ShipOps.renameShip(ship, name);
            if (rec.blueprint != null) rec.blueprint.name = name;
        }

        vault.addBound(newId);
        data.worldClaims.put(newId, vault.playerId);
        data.unclaimedSeenSince.remove(newId);
        if (!player.hasPermissions(2)) {
            actor.lastActionMs = now;
        }
        audit(vault, "出库", (name == null ? "?" : name) + " → #" + newId,
                player.getGameProfile().getName());
        data.setDirty();
        Vec3 pos = VS2ReflectionHelper.getShipPos(ship);
        String posHint = pos == null ? ("头顶+" + ShipYardConfig.DEPLOY_HEIGHT)
                : String.format("约 %.0f %.0f %.0f", pos.x, pos.y, pos.z);
        return "§a已出库 #" + newId + " 「" + (name == null ? "?" : name) + "」 @ " + posHint
                + "（绑定→" + vault.lastKnownName + "）";
    }

    /** 放弃保管船 → 无人认领 */
    public static String abandonStored(ServerPlayer player, UUID storageId) {
        ShipYardSavedData data = ShipYardSavedData.get(player.server);
        touchOnline(player);
        for (UUID ownerId : data.accessibleVaultOwners(player.getUUID())) {
            PlayerYardProfile vault = data.profile(ownerId);
            StoredShipRecord rec = vault.findVault(storageId);
            if (rec == null) continue;
            if (rec.listed) return "§c请先下架再放弃";
            UUID sid = rec.storageId;
            vault.vault.removeIf(r -> r.storageId.equals(sid));
            UnclaimedShipRecord u = new UnclaimedShipRecord(UUID.randomUUID(), rec.blueprint, "玩家放弃入库船");
            u.formerOwnerId = vault.playerId;
            u.formerOwnerName = vault.lastKnownName;
            u.nearestPlayerId = player.getUUID();
            u.nearestPlayerName = player.getGameProfile().getName();
            u.nearestPlayerDist = 0;
            u.setLastPos(player.position(), player.level().dimension());
            data.unclaimed.add(u);
            audit(vault, "放弃", rec.displayName == null ? "?" : rec.displayName,
                    player.getGameProfile().getName());
            data.setDirty();
            return "§e已送入无人认领（保留至 " + formatTime(u.expiresAtMs()) + "）";
        }
        return "§c找不到该船";
    }

    /**
     * 改名：保管船（仅主人）或指定/第一艘绑定船。
     * {@code storageId} 全 0 表示改绑定船名；{@code boundShipId} 0 表示第一艘。
     */
    public static String renameShip(ServerPlayer player, UUID storageId, String newNameRaw) {
        return renameShip(player, storageId, newNameRaw, 0L);
    }

    public static String renameShip(ServerPlayer player, UUID storageId, String newNameRaw, long boundShipId) {
        String newName = sanitizeShipName(newNameRaw);
        if (newName.isBlank()) return "§c名字不能为空";
        if (isAiOrSystemShipName(newName)) return "§c不能使用 AI/系统船前缀（ai_）";
        ShipYardSavedData data = ShipYardSavedData.get(player.server);
        PlayerYardProfile actor = data.profile(player.getUUID());
        touchOnline(player);
        boolean zeroId = storageId == null
                || (storageId.getMostSignificantBits() == 0 && storageId.getLeastSignificantBits() == 0);

        if (zeroId) {
            if (actor.boundCount() == 0) return "§c没有绑定船可改名";
            long shipId = boundShipId > 0 ? boundShipId : actor.primaryBoundId();
            if (!actor.isBound(shipId)) return "§c未绑定船 #" + shipId;
            VS2ShipOps.LocatedShip loc = VS2ShipOps.findOnServer(player.server, shipId);
            if (loc == null) return "§c绑定船未加载，无法改世界名（可先入库再改保管名）";
            String old = VS2ReflectionHelper.getShipSlug(loc.ship);
            if (!VS2ShipOps.renameShip(loc.ship, newName)) return "§c改名失败（VS API）";
            PlayerYardProfile.BoundEntry be = actor.findBound(shipId);
            if (be != null) be.lastName = newName;
            audit(actor, "改名", (old == null ? "#" + shipId : old) + " → " + newName,
                    player.getGameProfile().getName());
            data.setDirty();
            return "§a绑定船已改名「" + newName + "」";
        }

        // 保管船：仅主人可改
        PlayerYardProfile vault = data.profile(player.getUUID());
        StoredShipRecord rec = vault.findVault(storageId);
        if (rec == null) return "§c只能改自己保管库中的船名";
        if (rec.listed) return "§c请先下架再改名";
        String old = rec.displayName;
        rec.displayName = newName;
        if (rec.blueprint != null) rec.blueprint.name = newName;
        audit(vault, "改名", (old == null ? "?" : old) + " → " + newName,
                player.getGameProfile().getName());
        data.setDirty();
        return "§a已改名「" + newName + "」（出库时自动应用到船）";
    }

    /** 直接过户保管船给在线玩家（不经市场） */
    public static String transferStored(ServerPlayer player, UUID storageId, String targetName) {
        if (storageId == null || (storageId.getMostSignificantBits() == 0 && storageId.getLeastSignificantBits() == 0)) {
            return "§c无效船只";
        }
        if (targetName == null || targetName.isBlank()) return "§c请填写接收玩家名";
        ShipYardSavedData data = ShipYardSavedData.get(player.server);
        PlayerYardProfile from = data.profile(player.getUUID());
        touchOnline(player);
        StoredShipRecord rec = from.findVault(storageId);
        if (rec == null) return "§c只能过户自己保管库中的船";
        if (rec.listed) return "§c请先下架再过户";

        ServerPlayer online = player.server.getPlayerList().getPlayerByName(targetName.trim());
        UUID toId = null;
        String toName = targetName.trim();
        if (online != null) {
            toId = online.getUUID();
            toName = online.getGameProfile().getName();
        } else {
            for (PlayerYardProfile p : data.profiles.values()) {
                if (p.lastKnownName != null && p.lastKnownName.equalsIgnoreCase(toName)) {
                    toId = p.playerId;
                    toName = p.lastKnownName.isEmpty() ? toName : p.lastKnownName;
                    break;
                }
            }
        }
        if (toId == null) return "§c找不到玩家（需在线或曾用过船坞）: " + targetName;
        if (toId.equals(player.getUUID())) return "§c不能过户给自己";

        PlayerYardProfile to = data.profile(toId);
        if (to.vaultUsed() >= to.slotCap()) {
            return "§c对方保管库已满（" + to.vaultUsed() + "/" + to.slotCap() + "）";
        }

        from.vault.removeIf(r -> r.storageId.equals(storageId));
        rec.ownerId = toId;
        rec.listed = false;
        to.vault.add(rec);
        String shipLabel = rec.displayName == null ? "?" : rec.displayName;
        audit(from, "过户出", shipLabel + " → " + toName, player.getGameProfile().getName());
        audit(to, "过户入", shipLabel + " ← " + player.getGameProfile().getName(),
                player.getGameProfile().getName());
        data.setDirty();
        if (online != null) {
            online.displayClientMessage(Component.literal(
                    "§a收到船只过户「" + shipLabel + "」来自 " + player.getGameProfile().getName()), false);
        }
        return "§a已过户「" + shipLabel + "」→ " + toName;
    }

    public static String listOnMarket(ServerPlayer player, UUID storageId, String title, String desc, int price) {
        ShipYardSavedData data = ShipYardSavedData.get(player.server);
        PlayerYardProfile seller = data.profile(player.getUUID());
        touchOnline(player);
        if (price < ShipYardConfig.MIN_PRICE || price > ShipYardConfig.MAX_PRICE) {
            return "§c价格须在 " + ShipYardConfig.MIN_PRICE + "~" + ShipYardConfig.MAX_PRICE;
        }
        if (data.listingsBySeller(player.getUUID()) >= ShipYardConfig.MAX_MARKET_LISTINGS) {
            return "§c最多上架 " + ShipYardConfig.MAX_MARKET_LISTINGS + " 艘";
        }
        StoredShipRecord rec = seller.findVault(storageId);
        if (rec == null) return "§c只能上架自己保管库中的船（共享库请让主人上架）";
        if (rec.listed) return "§e已在上架中";
        if (title == null || title.isBlank()) title = rec.displayName == null || rec.displayName.isBlank()
                ? "待售船只" : rec.displayName;
        if (title.length() > 32) title = title.substring(0, 32);
        if (desc != null && desc.length() > 120) desc = desc.substring(0, 120);
        rec.listed = true;
        MarketListing m = new MarketListing(UUID.randomUUID(), player.getUUID(),
                player.getGameProfile().getName(), storageId, title, desc, price);
        data.market.add(m);
        data.setDirty();
        return "§a已上架「" + m.title + "」价格 " + price + " 支票";
    }

    public static String unlist(ServerPlayer player, UUID listingId) {
        ShipYardSavedData data = ShipYardSavedData.get(player.server);
        MarketListing m = data.findListing(listingId);
        if (m == null) return "§c商品不存在";
        if (!m.sellerId.equals(player.getUUID())) return "§c不是你的商品";
        PlayerYardProfile seller = data.profile(player.getUUID());
        StoredShipRecord rec = seller.findVault(m.storageId);
        if (rec != null) rec.listed = false;
        data.market.remove(m);
        data.setDirty();
        return "§e已下架";
    }

    /** 购买：强制头顶+30，无人绑定 */
    public static String buy(ServerPlayer buyer, UUID listingId) {
        ShipYardSavedData data = ShipYardSavedData.get(buyer.server);
        touchOnline(buyer);
        MarketListing m = data.findListing(listingId);
        if (m == null) return "§c商品不存在或已售出";
        if (m.sellerId.equals(buyer.getUUID())) return "§c不能买自己的船";

        PlayerYardProfile seller = data.profile(m.sellerId);
        StoredShipRecord rec = seller.findVault(m.storageId);
        if (rec == null || !rec.listed) {
            data.market.remove(m);
            data.setDirty();
            return "§c商品数据异常，已移除";
        }

        if (!ChequeCurrency.itemsPresent()) {
            return "§c支票物品未加载（需要 taov_core:emerald_cheque），无法交易";
        }
        if (!ChequeCurrency.tryTake(buyer, m.price)) {
            return "§c支票不足（需要 " + m.price + "，背包 "
                    + ChequeCurrency.balanceInInventory(buyer.getInventory()) + "）· 请把支票放进背包";
        }

        ServerLevel level = buyer.serverLevel();
        BlockPos origin = FullShipIO.originAbovePlayer(buyer.position(), rec.blueprint, level);
        Object ship = FullShipIO.deployKeepItems(level, rec.blueprint, origin, Rotation.NONE);
        if (ship == null) {
            ChequeCurrency.giveChequePoints(buyer, m.price); // 退款
            return "§c放出失败，已退款";
        }
        long newId = VS2ReflectionHelper.getShipId(ship);
        String deployName = rec.displayName;
        if ((deployName == null || deployName.isBlank()) && rec.blueprint != null) {
            deployName = rec.blueprint.name;
        }
        if (deployName != null && !deployName.isBlank()) {
            VS2ShipOps.renameShip(ship, deployName);
        }
        // 无人绑定
        data.unclaimedSeenSince.put(newId, System.currentTimeMillis());
        data.worldClaims.remove(newId);

        seller.vault.removeIf(r -> r.storageId.equals(rec.storageId));
        seller.pendingBalance += m.price;
        data.market.remove(m);
        audit(seller, "售出", (deployName == null ? "?" : deployName) + " · +" + m.price,
                buyer.getGameProfile().getName());
        PlayerYardProfile buyerProf = data.profile(buyer.getUUID());
        audit(buyerProf, "购买", (deployName == null ? "?" : deployName) + " · #" + newId + " · -" + m.price,
                buyer.getGameProfile().getName());
        data.setDirty();
        return "§a购买成功！船 #" + newId + "「" + (deployName == null ? "?" : deployName)
                + "」已生成在头顶上方（未绑定，请尽快认领）";
    }

    public static String insureBuy(ServerPlayer player, UUID storageId) {
        if (ArenaOps.blocksShipYard(player)) return "§c对战中不可投保";
        if (storageId == null || (storageId.getMostSignificantBits() == 0 && storageId.getLeastSignificantBits() == 0)) {
            return "§c请选择保管库中的船";
        }
        ShipYardSavedData data = ShipYardSavedData.get(player.server);
        PlayerYardProfile prof = data.profile(player.getUUID());
        touchOnline(player);
        long now = System.currentTimeMillis();
        if (prof.insurance != null && !prof.insurance.isActive(now)) {
            prof.insurance = null;
            data.setDirty();
        }
        if (prof.insurance != null && prof.insurance.isActive(now)) {
            return "§c已有有效保单（每人同时一张）。等过期或理赔后再投保";
        }
        StoredShipRecord rec = prof.findVault(storageId);
        if (rec == null) {
            for (UUID ownerId : data.accessibleVaultOwners(player.getUUID())) {
                if (ownerId.equals(player.getUUID())) continue;
                if (data.profile(ownerId).findVault(storageId) != null) {
                    return "§c只能给自己的保管船投保（共享库不可）";
                }
            }
            return "§c保管库中没有这艘船";
        }
        if (rec.blueprint == null) return "§c保管库中没有这艘船";
        if (rec.ownerId != null && !rec.ownerId.equals(player.getUUID())) {
            return "§c只能给自己的保管船投保（共享库不可）";
        }
        if (rec.listed) return "§c已上架的船不能投保";
        int price = ShipYardConfig.insurePrice(rec.blueprint.blockCount);
        if (!ChequeCurrency.tryTake(player, price)) {
            return "§c投保需要 " + price + " 支票（背包，绿宝石券）。当前 "
                    + ChequeCurrency.balanceInInventory(player.getInventory());
        }
        AircraftBlueprint frozen = BlueprintInventoryStrip.freezeEmpty(rec.blueprint);
        if (frozen == null) {
            ChequeCurrency.giveChequePoints(player, price);
            return "§c冻结空仓蓝图失败，已退款";
        }
        String name = rec.displayName;
        if (name == null || name.isBlank()) name = rec.blueprint.name;
        if (name == null || name.isBlank()) name = "未命名";
        HullInsurancePolicy pol = new HullInsurancePolicy(UUID.randomUUID());
        pol.shipName = name;
        pol.blocks = rec.blueprint.blockCount;
        pol.premium = price;
        pol.boughtAtMs = now;
        pol.expiresAtMs = now + ShipYardConfig.INSURE_DURATION_MS;
        pol.claimsLeft = ShipYardConfig.INSURE_CLAIMS;
        pol.blueprint = frozen;
        pol.sourceStorageId = rec.storageId;
        pol.liveShipId = 0;
        prof.insurance = pol;
        audit(prof, "投保", pol.shipName + " · " + pol.blocks + "块 · " + price + "支票",
                player.getGameProfile().getName());
        data.setDirty();
        return "§a已投保「" + pol.shipName + "」· " + price + " 支票 · 2天内可理赔 1 次（空仓船体）";
    }

    public static String insureClaim(ServerPlayer player) {
        if (ArenaOps.blocksShipYard(player)) return "§c对战中不可理赔";
        ShipYardSavedData data = ShipYardSavedData.get(player.server);
        PlayerYardProfile prof = data.profile(player.getUUID());
        touchOnline(player);
        long now = System.currentTimeMillis();
        if (prof.insurance != null && !prof.insurance.isActive(now)) {
            prof.insurance = null;
            data.setDirty();
        }
        HullInsurancePolicy pol = prof.insurance;
        if (pol == null || !pol.isActive(now)) {
            return "§c没有有效保单";
        }
        if (!player.hasPermissions(2) && prof.onCooldown(now)) {
            return "§c出库冷却中，剩余 " + (prof.cooldownLeftMs(now) / 1000) + " 秒（理赔共用）";
        }
        // 保单只认投保的那条保管记录及其出库后的船，不再拿「第一艘绑定船」当残骸
        if (pol.sourceStorageId == null) {
            return "§c旧版保单未记录投保船，无法理赔（到期后请重新投保）";
        }
        if (anyVaultHolds(data, pol.sourceStorageId)) {
            return "§c投保的船仍在保管库（或市场挂牌）中，出库后损毁才能理赔";
        }
        long wreckId = pol.liveShipId;
        if (wreckId <= 0) {
            return "§c投保的船未从保管库出库，或已入库/回收/解绑/过户，无法理赔";
        }
        ServerLevel wreckLevel = null;
        Object wreck = null;
        VS2ShipOps.LocatedShip wreckLoc = VS2ShipOps.findOnServer(player.server, wreckId);
        if (wreckLoc != null) {
            UUID wreckClaim = data.worldClaims.get(wreckId);
            if (!prof.isBound(wreckId) || (wreckClaim != null && !wreckClaim.equals(player.getUUID()))) {
                return "§c投保的船 #" + wreckId + " 仍在世界中但已不归你绑定，无法理赔";
            }
            wreckLevel = wreckLoc.level;
            wreck = wreckLoc.ship;
        }
        boolean wreckBound = prof.isBound(wreckId);
        if (!wreckBound && !prof.canBindMore()) {
            return "§c世界绑定已满，请先入库或解绑一艘再理赔";
        }
        ServerLevel level = player.serverLevel();
        BlockPos origin = FullShipIO.originAbovePlayer(player.position(), pol.blueprint, level);
        AABB spawnBox = new AABB(origin).inflate(64.0);
        Set<UUID> beforeItems = snapshotItemEntities(level, spawnBox);
        Object ship = FullShipIO.deployKeepItems(level, pol.blueprint, origin, Rotation.NONE);
        if (ship == null) {
            removeNewItemEntities(level, spawnBox, beforeItems);
            return "§c放出失败，保单未消耗，残骸未动";
        }
        removeNewItemEntities(level, spawnBox, beforeItems);
        long newId = VS2ReflectionHelper.getShipId(ship);
        if (pol.shipName != null && !pol.shipName.isBlank()) {
            VS2ShipOps.renameShip(ship, pol.shipName);
        }
        data.worldClaims.put(newId, player.getUUID());
        data.unclaimedSeenSince.remove(newId);
        if (wreckId != newId) {
            UUID oldClaim = data.worldClaims.get(wreckId);
            if (oldClaim != null && oldClaim.equals(player.getUUID())) data.worldClaims.remove(wreckId);
            data.unclaimedSeenSince.remove(wreckId);
        }
        if (wreckBound && wreckId != newId) {
            prof.replaceBound(wreckId, newId);
        } else {
            prof.addBound(newId);
        }
        healBinding(player.server, data, prof);
        if (wreck != null && wreckLevel != null && wreckId != 0 && wreckId != newId) {
            AABB worldBox = VS2ReflectionHelper.getShipAABB(wreck);
            Set<UUID> wreckItems = snapshotItemEntities(wreckLevel, worldBox);
            AABB yard = VS2ReflectionHelper.getShipyardAABB(wreck);
            ServerLevel yardLevel = VS2ReflectionHelper.resolveShipyardLevel(wreck, wreckLevel);
            if (yardLevel == null) yardLevel = wreckLevel;
            boolean deleted = false;
            ShipYardCaptureGuard.begin();
            try {
                if (yard != null) {
                    for (long cid : BlueprintControlCraft.discoverCompanionShipIds(yardLevel, yard, wreckId, wreck)) {
                        if (cid == newId || cid <= 0) continue;
                        for (ServerLevel lv : player.server.getAllLevels()) {
                            if (VS2ShipOps.deleteShipById(lv, cid)) break;
                        }
                    }
                }
                deleted = VS2ShipOps.deleteShip(wreckLevel, wreck);
            } catch (Exception e) {
                System.err.println("[ShipYard] insurance claim delete wreck #" + wreckId + " failed: " + e);
            } finally {
                ShipYardCaptureGuard.end();
                removeNewItemEntities(wreckLevel, worldBox, wreckItems);
            }
            if (!deleted) {
                audit(prof, "理赔", pol.shipName + " · 旧船#" + wreckId + "删失败已解绑",
                        player.getGameProfile().getName());
            }
        }
        String shipName = pol.shipName == null || pol.shipName.isBlank() ? "?" : pol.shipName;
        int blocks = pol.blocks;
        pol.claimsLeft = 0;
        pol.blueprint = null;
        prof.insurance = null;
        if (!player.hasPermissions(2)) {
            prof.lastActionMs = now;
        }
        audit(prof, "理赔", shipName + " · " + blocks + "块 · 新船#" + newId,
                player.getGameProfile().getName());
        data.setDirty();
        return "§a理赔完成：空仓船体 #" + newId + "「" + shipName + "」已放出并绑定（残骸不掉落）";
    }

    /**
     * 传送到指定绑定船甲板上方。未加载时按 lastKnown 强制加载区块。
     */
    public static String gotoBoundShip(ServerPlayer player) {
        return gotoBoundShip(player, 0L);
    }

    public static String gotoBoundShip(ServerPlayer player, long shipId) {
        ShipYardSavedData data = ShipYardSavedData.get(player.server);
        PlayerYardProfile prof = data.profile(player.getUUID());
        touchOnline(player);
        healBinding(player.server, data, prof);
        if (prof.boundCount() == 0) {
            return "§c未绑定船只（保管库蓝图无法传送，请先出库并认领）";
        }
        long id = shipId > 0 ? shipId : prof.primaryBoundId();
        if (!prof.isBound(id)) return "§c未绑定船 #" + id;
        PlayerYardProfile.BoundEntry be = prof.findBound(id);
        String lastDim = be == null ? "" : be.lastDim;
        double lx = be == null ? 0 : be.lastX;
        double ly = be == null ? 0 : be.lastY;
        double lz = be == null ? 0 : be.lastZ;
        String err = VS2ShipOps.teleportPlayerToShip(player, id, lastDim, lx, ly, lz);
        if (err != null) return err;
        String name = be != null && be.lastName != null && !be.lastName.isBlank() ? be.lastName : null;
        VS2ShipOps.LocatedShip loc = VS2ShipOps.findOnServer(player.server, id);
        if (loc != null) {
            String slug = VS2ReflectionHelper.getShipSlug(loc.ship);
            if (slug != null && !slug.isBlank()) name = slug;
            Vec3 pos = VS2ReflectionHelper.getShipPos(loc.ship);
            if (pos != null && VS2ShipOps.isReasonableWorldPos(pos) && be != null) {
                be.lastName = name == null ? be.lastName : name;
                be.lastDim = loc.level.dimension().location().toString();
                be.lastX = pos.x;
                be.lastY = pos.y;
                be.lastZ = pos.z;
            }
        }
        audit(prof, "登船", "#" + id + (name == null || name.isBlank() ? "" : " " + name),
                player.getGameProfile().getName());
        data.setDirty();
        return "§a已传送到绑定船 #" + id
                + (name == null || name.isBlank() ? "" : "「" + name + "」");
    }

    public static String withdraw(ServerPlayer player) {
        ShipYardSavedData data = ShipYardSavedData.get(player.server);
        PlayerYardProfile p = data.profile(player.getUUID());
        touchOnline(player);
        if (p.pendingBalance <= 0) return "§e没有可提取货款";
        if (!ChequeCurrency.itemsPresent()) return "§c未安装 taov_core 支票物品";
        long amt = p.pendingBalance;
        p.pendingBalance = 0;
        data.setDirty();
        ChequeCurrency.giveChequePoints(player, (int) Math.min(Integer.MAX_VALUE, amt));
        return "§a已提取 " + amt + " 支票点数";
    }

    /**
     * 主人离线超时时：世界上的认领船 → 捕获进其保管库（船坞），再删世界船。
     * 保管库满则进回收站并保留 formerOwner，避免丢船。
     */
    public static void reclaimWorldShipToOwnerVault(MinecraftServer server, ServerLevel level, Object ship,
                                                   UUID ownerId, String ownerName, String reason) {
        if (server == null || level == null || ship == null || ownerId == null) return;
        if (isAiOrSystemShip(ship)) return;

        ShipYardSavedData data = ShipYardSavedData.get(server);
        long id = VS2ReflectionHelper.getShipId(ship);
        String slug = VS2ReflectionHelper.getShipSlug(ship);
        AABB worldBox = VS2ReflectionHelper.getShipAABB(ship);
        Set<UUID> itemsBefore = snapshotItemEntities(level, worldBox);
        PlayerYardProfile vault = data.profile(ownerId);
        if (ownerName != null && !ownerName.isBlank()) vault.lastKnownName = ownerName;

        AircraftBlueprint bp;
        ShipYardCaptureGuard.begin();
        try {
            bp = FullShipIO.captureKeepItems(level, ship, slug == null ? ("#" + id) : slug);
            if (bp == null) {
                // 捕获失败：不删船，避免无备份丢失；本次运行不再重试，免得一直占回收名额
                RECLAIM_FAILED.add(id);
                com.yourname.radaraddon.RadarAddonMod.LOGGER.error(
                        "[ShipYard] offline reclaim: capture failed ship #{}; skipped until restart", id);
                return;
            }
            Vec3 lastPos = VS2ReflectionHelper.getShipPos(ship);
            BlueprintControlCraft.deleteCompanionShips(level, bp.companions);
            if (!VS2ShipOps.deleteShip(level, ship)) {
                RECLAIM_FAILED.add(id);
                if (shipExistsAnywhere(server, id)) {
                    // 原船仍在：不写备份（否则每 10 秒复制一艘）
                    com.yourname.radaraddon.RadarAddonMod.LOGGER.error(
                            "[ShipYard] offline reclaim: delete ship #{} failed, original still exists; no backup", id);
                    return;
                }
                // 删失败且原船已不在：蓝图进回收站备份
                UnclaimedShipRecord backup = new UnclaimedShipRecord(UUID.randomUUID(), bp,
                        reason + " · 删船失败备份");
                backup.formerOwnerId = ownerId;
                backup.formerOwnerName = vault.lastKnownName;
                data.unclaimed.add(backup);
                data.setDirty();
                return;
            }
            com.yourname.radaraddon.blueprint.BlueprintTaovShipRegistry.remove(level, id);
            data.worldClaims.remove(id);
            data.unclaimedSeenSince.remove(id);
            unbindFromAll(data, id);

            if (vault.vaultUsed() < vault.slotCap()) {
                String name = bp.name == null || bp.name.isBlank() ? ("#" + id) : bp.name;
                StoredShipRecord rec = new StoredShipRecord(UUID.randomUUID(), ownerId, name, bp);
                vault.vault.add(rec);
                insuranceShipStored(data, id, rec.storageId);
                audit(vault, "离线入库", name + "（" + reason + "）", null);
            } else {
                insuranceShipStored(data, id, null);
                UnclaimedShipRecord u = new UnclaimedShipRecord(UUID.randomUUID(), bp,
                        reason + " · 保管库已满");
                u.formerOwnerId = ownerId;
                u.formerOwnerName = vault.lastKnownName;
                if (lastPos != null) {
                    u.setLastPos(lastPos, level.dimension());
                } else if (worldBox != null) {
                    u.setLastPos(worldBox.getCenter(), level.dimension());
                }
                data.unclaimed.add(u);
            }
            data.setDirty();
        } finally {
            ShipYardCaptureGuard.end();
            removeNewItemEntities(level, worldBox, itemsBefore);
        }
    }

    public static void reclaimWorldShip(MinecraftServer server, ServerLevel level, Object ship,
                                        String reason, UUID formerId, String formerName) {
        ShipYardSavedData data = ShipYardSavedData.get(server);
        long id = VS2ReflectionHelper.getShipId(ship);
        if (isPlayerBoundShip(data, id)
                || com.yourname.radaraddon.blueprint.BlueprintTaovShipRegistry.isHarborRegistered(server, id)) {
            data.unclaimedSeenSince.remove(id);
            data.setDirty();
            return;
        }
        if (isAiOrSystemShip(ship)) {
            // AI/系统船永不进回收站
            data.unclaimedSeenSince.remove(id);
            data.setDirty();
            return;
        }
        String slug = VS2ReflectionHelper.getShipSlug(ship);
        AABB worldBox = VS2ReflectionHelper.getShipAABB(ship);
        Set<UUID> itemsBefore = snapshotItemEntities(level, worldBox);

        AircraftBlueprint bp;
        ShipYardCaptureGuard.begin();
        try {
            bp = FullShipIO.captureKeepItems(level, ship, slug == null ? ("#" + id) : slug);
            if (bp == null) {
                // 捕获失败：绝不删船（拆襟翼后若删会丢动态结构）
                System.err.println("[ShipYard] reclaim aborted, capture failed ship #" + id);
                data.unclaimedSeenSince.put(id, System.currentTimeMillis());
                data.setDirty();
                return;
            }
            NearInfo near = nearestPlayer(server, VS2ReflectionHelper.getShipPos(ship));
            UnclaimedShipRecord u = new UnclaimedShipRecord(UUID.randomUUID(), bp, reason);
            u.formerOwnerId = formerId;
            u.formerOwnerName = formerName;
            u.nearestPlayerId = near.id;
            u.nearestPlayerName = near.name;
            u.nearestPlayerDist = near.distMeters;
            Vec3 lastPos = VS2ReflectionHelper.getShipPos(ship);
            u.setLastPos(lastPos, level.dimension());
            BlueprintControlCraft.deleteCompanionShips(level, bp.companions);
            if (!VS2ShipOps.deleteShip(level, ship)) {
                RECLAIM_FAILED.add(id);
                com.yourname.radaraddon.RadarAddonMod.LOGGER.error(
                        "[ShipYard] reclaim: delete ship #{} failed; skipped until restart", id);
                return;
            }
            insuranceShipStored(data, id, null);
            com.yourname.radaraddon.blueprint.BlueprintTaovShipRegistry.remove(level, id);
            data.worldClaims.remove(id);
            data.unclaimedSeenSince.remove(id);
            unbindFromAll(data, id);
            data.unclaimed.add(u);
            data.setDirty();
        } finally {
            ShipYardCaptureGuard.end();
            removeNewItemEntities(level, worldBox, itemsBefore);
        }
    }

    private static Set<UUID> snapshotItemEntities(ServerLevel level, AABB box) {
        Set<UUID> ids = new HashSet<>();
        if (level == null || box == null) return ids;
        try {
            List<ItemEntity> list = level.getEntitiesOfClass(ItemEntity.class, box.inflate(8));
            for (ItemEntity e : list) {
                if (e != null) ids.add(e.getUUID());
            }
        } catch (Exception ignored) {}
        return ids;
    }

    private static void removeNewItemEntities(ServerLevel level, AABB box, Set<UUID> before) {
        if (level == null || box == null) return;
        if (before == null) before = Set.of();
        try {
            List<ItemEntity> list = level.getEntitiesOfClass(ItemEntity.class, box.inflate(8));
            for (ItemEntity e : list) {
                if (e == null || e.isRemoved()) continue;
                if (before.contains(e.getUUID())) continue;
                e.discard();
            }
        } catch (Exception ignored) {}
    }

    private record NearInfo(UUID id, String name, double distMeters) {}

    private static NearInfo nearestPlayer(MinecraftServer server, Vec3 pos) {
        if (pos == null) return new NearInfo(null, "-", -1);
        ServerPlayer best = null;
        double bestD = Double.MAX_VALUE;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            double d = p.position().distanceTo(pos);
            if (d < bestD) {
                bestD = d;
                best = p;
            }
        }
        if (best == null) return new NearInfo(null, "-", -1);
        return new NearInfo(best.getUUID(), best.getGameProfile().getName(), bestD);
    }

    private static double distanceToAabb(Vec3 p, AABB box) {
        double dx = Math.max(box.minX - p.x, Math.max(0.0, p.x - box.maxX));
        double dy = Math.max(box.minY - p.y, Math.max(0.0, p.y - box.maxY));
        double dz = Math.max(box.minZ - p.z, Math.max(0.0, p.z - box.maxZ));
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /** 物理结构附近 range 格内是否有同维度玩家 */
    private static boolean anyPlayerNearShip(ServerLevel level, Object ship, double range) {
        if (level == null || ship == null) return false;
        AABB box = VS2ReflectionHelper.getShipAABB(ship);
        Vec3 pos = VS2ReflectionHelper.getShipPos(ship);
        for (ServerPlayer p : level.players()) {
            if (p == null || p.isRemoved()) continue;
            if (box != null) {
                if (distanceToAabb(p.position(), box) <= range) return true;
            } else if (pos != null && p.position().distanceTo(pos) <= range) {
                return true;
            }
        }
        return false;
    }

    private static void notifyNearbyUnbound(ServerLevel level, Object ship, double range) {
        if (level == null || ship == null) return;
        AABB box = VS2ReflectionHelper.getShipAABB(ship);
        Vec3 pos = VS2ReflectionHelper.getShipPos(ship);
        Component msg = Component.literal("§e这艘船还没绑定");
        for (ServerPlayer p : level.players()) {
            if (p == null || p.isRemoved()) continue;
            boolean near = false;
            if (box != null) near = distanceToAabb(p.position(), box) <= range;
            else if (pos != null) near = p.position().distanceTo(pos) <= range;
            if (near) p.displayClientMessage(msg, false);
        }
    }

    public static String toggleAutoReclaimUnclaimed(ServerPlayer player) {
        if (!player.hasPermissions(2)) return "§c权限不足（需 OP）";
        ShipYardSavedData data = ShipYardSavedData.get(player.server);
        data.autoReclaimUnclaimedWorld = !data.autoReclaimUnclaimedWorld;
        data.setDirty();
        return data.autoReclaimUnclaimedWorld
                ? "§a已开启：无人认领船满 24 小时自动保存到回收站"
                : "§e已关闭：无人认领船不再自动回收";
    }

    public static String toggleAutoReclaimOwnerOffline(ServerPlayer player) {
        if (!player.hasPermissions(2)) return "§c权限不足（需 OP）";
        ShipYardSavedData data = ShipYardSavedData.get(player.server);
        data.autoReclaimOwnerOffline = !data.autoReclaimOwnerOffline;
        data.setDirty();
        return data.autoReclaimOwnerOffline
                ? "§a已开启：主人 7 天未上线，世界认领船自动收进其保管库"
                : "§e已关闭：主人离线不再自动入库";
    }

    public static String toggleAutoMarketExpire(ServerPlayer player) {
        if (!player.hasPermissions(2)) return "§c权限不足（需 OP）";
        ShipYardSavedData data = ShipYardSavedData.get(player.server);
        data.autoMarketExpire = !data.autoMarketExpire;
        data.setDirty();
        return data.autoMarketExpire
                ? "§a已开启：市场挂牌 3 天未售自动进回收站"
                : "§e已关闭：市场挂牌不再自动过期";
    }

    public static String toggleAutoExpireUnclaimed(ServerPlayer player) {
        if (!player.hasPermissions(2)) return "§c权限不足（需 OP）";
        ShipYardSavedData data = ShipYardSavedData.get(player.server);
        data.autoExpireUnclaimed = !data.autoExpireUnclaimed;
        data.setDirty();
        return data.autoExpireUnclaimed
                ? "§a已开启：回收站无人认领记录满 14 天自动删除"
                : "§e已关闭：回收站记录不再自动过期删除";
    }

    /** 周期：未认领 24h→回收站；主人离线 7 天世界船→其保管库；市场过期搬库 */
    public static void serverTick(MinecraftServer server) {
        if (server.getTickCount() % 200 != 0) return; // 10s
        long now = System.currentTimeMillis();
        ShipYardSavedData data = ShipYardSavedData.get(server);
        boolean dirty = false;

        // 更新在线 seen
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            PlayerYardProfile pr = data.profile(p.getUUID());
            pr.lastSeenMs = now;
            pr.lastKnownName = p.getGameProfile().getName();
        }

        // 全船捕获很重：每 tick 周期最多回收 1 艘世界船，避免卡服
        boolean worldAuto = data.autoReclaimUnclaimedWorld || data.autoReclaimOwnerOffline;
        if (worldAuto) {
        int worldReclaims = 0;
        final int MAX_WORLD_RECLAIMS = 1;
        // 一趟收集控制学附属船 id，避免把襟翼/伺服当独立无人船回收
        Set<Long> ccCompanions = BlueprintControlCraft.collectAllReferencedCompanionIds(server);
        outer:
        for (ServerLevel level : server.getAllLevels()) {
            for (Object ship : VS2ReflectionHelper.getAllShips(level)) {
                if (worldReclaims >= MAX_WORLD_RECLAIMS) break outer;
                long id = VS2ReflectionHelper.getShipId(ship);
                if (id <= 0) continue;
                if (RECLAIM_FAILED.contains(id)) continue;
                if (isAiOrSystemShip(ship)) {
                    // 永不计时、永不回收
                    if (data.unclaimedSeenSince.remove(id) != null) dirty = true;
                    continue;
                }
                // 控制学伺服/集成襟翼等附属船：绝不当独立无人船回收（否则主船还在、动态结构被拆没）
                if (ccCompanions.contains(id)) {
                    if (data.unclaimedSeenSince.remove(id) != null) dirty = true;
                    continue;
                }
                // 飞机库坞申请的 48h 回收豁免
                if (data.isShipReclaimProtected(id, now)) {
                    if (data.unclaimedSeenSince.remove(id) != null) dirty = true;
                    continue;
                }
                if (isPlayerBoundShip(data, id)
                        || com.yourname.radaraddon.blueprint.BlueprintTaovShipRegistry.isHarborRegistered(server, id)) {
                    if (data.unclaimedSeenSince.remove(id) != null) dirty = true;
                    continue;
                }
                UUID owner = data.worldClaims.get(id);
                if (owner == null) {
                    if (!data.autoReclaimUnclaimedWorld) {
                        // 开关关闭：仍记录首次发现时间，但不回收/延期
                        data.unclaimedSeenSince.putIfAbsent(id, now);
                        continue;
                    }
                    data.unclaimedSeenSince.putIfAbsent(id, now);
                    Long since = data.unclaimedSeenSince.get(id);
                    if (since != null && now - since >= ShipYardConfig.UNCLAIMED_WORLD_MS) {
                        double near = ShipYardConfig.UNCLAIMED_NEAR_PLAYER_BLOCKS;
                        if (anyPlayerNearShip(level, ship, near)) {
                            // 附近有人：延期下一次 24h，并提示未绑定
                            data.unclaimedSeenSince.put(id, now);
                            notifyNearbyUnbound(level, ship, near);
                            dirty = true;
                        } else {
                            reclaimWorldShip(server, level, ship, "1天内无人认领 · 回收于 " + formatTime(now),
                                    null, "-");
                            worldReclaims++;
                            dirty = true;
                        }
                    }
                } else {
                    data.unclaimedSeenSince.remove(id);
                    PlayerYardProfile op = data.profiles.get(owner);
                    if (data.autoReclaimOwnerOffline && op != null
                            && now - op.lastSeenMs >= ShipYardConfig.OWNER_OFFLINE_MS) {
                        // 主人离线 7 天：世界上的认领船自动收进其船坞保管库（不是永久删除）
                        reclaimWorldShipToOwnerVault(server, level, ship, owner, op.lastKnownName,
                                "主人7天未上线 · 入库于 " + formatTime(now));
                        worldReclaims++;
                        dirty = true;
                    }
                }
            }
        }
        }

        // 主人离线：保管库内蓝图保留在船坞，不再自动踢进回收站

        for (MarketListing m : new java.util.ArrayList<>(data.market)) {
            if (!data.autoMarketExpire || !m.expired(now)) continue;
            PlayerYardProfile seller = data.profile(m.sellerId);
            StoredShipRecord rec = seller.findVault(m.storageId);
            data.market.remove(m);
            dirty = true;
            if (rec != null) {
                seller.vault.removeIf(r -> r.storageId.equals(rec.storageId));
                seller.pendingBalance += ShipYardConfig.MARKET_RECYCLE_PRICE;
                UnclaimedShipRecord u = new UnclaimedShipRecord(UUID.randomUUID(), rec.blueprint,
                        "市场3天未售·回收价64 · 回收于 " + formatTime(now));
                u.formerOwnerId = seller.playerId;
                u.formerOwnerName = seller.lastKnownName;
                data.unclaimed.add(u);
            }
        }

        if (data.autoExpireUnclaimed) {
            int before = data.unclaimed.size();
            data.unclaimed.removeIf(u -> u.expired(now));
            if (data.unclaimed.size() != before) dirty = true;
        }

        if (data.pruneBayProtect(now)) dirty = true;

        int auditBefore = data.recycleAudit.size();
        data.pruneRecycleAudit(now);
        if (data.recycleAudit.size() != auditBefore) dirty = true;

        for (PlayerYardProfile p : data.profiles.values()) {
            if (p.insurance != null && !p.insurance.isActive(now)) {
                p.insurance = null;
                dirty = true;
            }
        }

        if (dirty) data.setDirty();
    }

    public static String adminDeleteUnclaimed(ServerPlayer actor, UUID id) {
        ShipYardSavedData data = ShipYardSavedData.get(actor.server);
        UnclaimedShipRecord u = data.findUnclaimed(id);
        if (u == null) return "§c条目不存在";
        data.unclaimed.remove(u);
        data.appendRecycleAudit(RecycleBinAuditEntry.delete(actor, u));
        data.setDirty();
        return "§c已永久删除无人认领船 " + (u.blueprint == null ? id.toString() : u.blueprint.name);
    }

    /** @deprecated 请用带玩家的重载以便写入审计 */
    public static String adminDeleteUnclaimed(MinecraftServer server, UUID id) {
        ShipYardSavedData data = ShipYardSavedData.get(server);
        UnclaimedShipRecord u = data.findUnclaimed(id);
        if (u == null) return "§c条目不存在";
        data.unclaimed.remove(u);
        data.setDirty();
        return "§c已永久删除无人认领船 " + (u.blueprint == null ? id.toString() : u.blueprint.name);
    }

    public static String adminDeployUnclaimed(ServerPlayer admin, UUID id) {
        ShipYardSavedData data = ShipYardSavedData.get(admin.server);
        UnclaimedShipRecord u = data.findUnclaimed(id);
        if (u == null) return "§c条目不存在";
        BlockPos origin = FullShipIO.originAbovePlayer(admin.position(), u.blueprint, admin.serverLevel());
        int sea = com.yourname.radaraddon.RadarSeaMask.seaLevelAt(
                admin.serverLevel(), admin.getX(), admin.getZ());
        int minLocalY = Integer.MAX_VALUE;
        if (u.blueprint != null) {
            for (var e : u.blueprint.blocks) minLocalY = Math.min(minLocalY, e.y());
        }
        // #region agent log
        MyshipPhysDebugLog.log(
                "C,E",
                "ShipYardOps.adminDeployUnclaimed",
                "before deploy",
                "{\"playerY\":" + MyshipPhysDebugLog.fmt(admin.getY())
                        + ",\"sea\":" + sea
                        + ",\"origin\":[" + origin.getX() + "," + origin.getY() + "," + origin.getZ() + "]"
                        + ",\"deployHeight\":" + ShipYardConfig.DEPLOY_HEIGHT
                        + ",\"sizeY\":" + (u.blueprint == null ? -1 : u.blueprint.sizeY)
                        + ",\"minLocalY\":" + minLocalY
                        + ",\"captureWorldY\":" + MyshipPhysDebugLog.fmt(
                                u.blueprint == null ? Double.NaN : u.blueprint.captureWorldY)
                        + "}");
        // #endregion
        Object ship = FullShipIO.deployKeepItems(admin.serverLevel(), u.blueprint, origin, Rotation.NONE);
        if (ship == null) return "§c放出失败";
        long newId = VS2ReflectionHelper.getShipId(ship);
        data.unclaimed.remove(u);
        data.unclaimedSeenSince.put(newId, System.currentTimeMillis());
        data.appendRecycleAudit(RecycleBinAuditEntry.deploy(admin, u, origin, admin.serverLevel().dimension(), newId));
        data.setDirty();
        return "§a已放出无人认领船 #" + newId + "（未绑定）";
    }

    /** 放出失败时把蓝图塞进回收站，避免永久丢失 */
    public static void stashBlueprintToUnclaimed(MinecraftServer server, AircraftBlueprint bp, String reason) {
        if (server == null || bp == null || bp.blocks.isEmpty()) return;
        ShipYardSavedData data = ShipYardSavedData.get(server);
        UnclaimedShipRecord u = new UnclaimedShipRecord(UUID.randomUUID(), bp,
                reason == null ? "放出失败备份" : reason);
        if (!Double.isNaN(bp.captureWorldX)) {
            u.setLastPos(bp.captureWorldX, bp.captureWorldY, bp.captureWorldZ, "unknown");
        }
        data.unclaimed.add(u);
        data.setDirty();
    }
}
