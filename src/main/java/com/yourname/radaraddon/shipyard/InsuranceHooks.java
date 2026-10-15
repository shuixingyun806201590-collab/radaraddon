package com.yourname.radaraddon.shipyard;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.server.MinecraftServer;

import java.util.UUID;

/**
 * EW-06 追踪的服务端调用点：把 {@link InsuranceLineage} 的状态变化落到存档，并维护瞬态索引
 * {@link ShipYardSavedData#insuredLive}（live 船 id → 投保人）。只在服务端线程调用。
 */
public final class InsuranceHooks {

    private InsuranceHooks() {}

    /** 自己人：投保人、投保人的伙伴、伙伴表里有投保人的库主。按 id 直查，不扫全部玩家。 */
    public static boolean isFriend(ShipYardSavedData data, UUID holder, UUID who) {
        if (who == null || holder == null) return false;
        if (who.equals(holder)) return true;
        PlayerYardProfile h = data.profiles.get(holder);
        if (h != null && h.partners.contains(who)) return true;
        PlayerYardProfile w = data.profiles.get(who);
        return w != null && w.partners.contains(holder);
    }

    /** 出库放出成功后。 */
    public static void retrieved(ShipYardSavedData data, PlayerYardProfile vault, UUID storageId, long newShipId) {
        if (vault == null || vault.insurance == null) return;
        if (InsuranceLineage.onRetrieved(vault.insurance, storageId, newShipId)) {
            data.insuredLive.put(newShipId, vault.playerId);
            data.setDirty();
        }
    }

    /** 入库、离线回收进库主库：记录写入库主库之后。 */
    public static void stored(ShipYardSavedData data, PlayerYardProfile vault, long shipId, UUID newStorageId) {
        if (vault == null || vault.insurance == null) return;
        if (InsuranceLineage.onStored(vault.insurance, shipId, newStorageId)) {
            data.insuredLive.remove(shipId);
            data.setDirty();
        }
    }

    /** 排障重放把 worldClaims 迁到新 id 的同一处。 */
    public static void remapped(ShipYardSavedData data, UUID owner, long oldShipId, long newShipId) {
        PlayerYardProfile p = owner == null ? null : data.profiles.get(owner);
        if (p == null || p.insurance == null) return;
        if (InsuranceLineage.onRemapped(p.insurance, oldShipId, newShipId)) {
            data.insuredLive.remove(oldShipId);
            data.insuredLive.put(newShipId, owner);
            data.setDirty();
        }
    }

    /** {@code VS2ShipOps.deleteShip} 删除成功后（定死这一处）。 */
    public static void onModDeleted(MinecraftServer server, long shipId) {
        if (server == null || shipId <= 0L) return;
        ShipYardSavedData data = ShipYardSavedData.get(server);
        UUID holder = data.insuredLive.get(shipId);
        if (holder == null) return;
        data.insuredLive.remove(shipId);
        PlayerYardProfile p = data.profiles.get(holder);
        if (p != null && InsuranceLineage.onModDeleted(p.insurance, shipId)) {
            data.setDirty();
        }
    }

    /**
     * 上架 / 过户 / 放弃动到投保的记录：作废保单（不退费）、审计一行。
     *
     * @return 给玩家的追加提示；没作废返回空串
     */
    public static String voidIfInsured(ShipYardSavedData data, PlayerYardProfile owner, UUID storageId,
                                       String action, String actor) {
        if (owner == null || !InsuranceLineage.voidsOn(owner.insurance, storageId)) return "";
        String name = owner.insurance.shipName == null ? "?" : owner.insurance.shipName;
        owner.insurance = null;
        owner.appendAudit(YardAuditEntry.of("保单作废", name + " · " + action, actor));
        data.setDirty();
        RadarAddonMod.LOGGER.info("[ShipYard] insurance voided owner={} ship={} by {}", owner.playerId, name, action);
        return " §e（该船保单已作废）";
    }

    /** 读档后重建索引：只收有效、正在世界上追踪的保单。 */
    public static void rebuildIndex(ShipYardSavedData data) {
        data.insuredLive.clear();
        long now = System.currentTimeMillis();
        for (PlayerYardProfile p : data.profiles.values()) {
            HullInsurancePolicy pol = p.insurance;
            if (pol != null && pol.isActive(now) && !pol.gone && pol.liveShipId > 0L) {
                data.insuredLive.put(pol.liveShipId, p.playerId);
            }
        }
    }
}
