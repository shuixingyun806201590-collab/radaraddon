package com.yourname.radaraddon.shipyard;

import java.util.UUID;
import java.util.function.LongFunction;
import java.util.function.Predicate;

/**
 * 投保船的去向追踪（EW-06 第 3 段 B），只改保单字段，纯函数。
 * 服务端调用点与瞬态索引 {@code insuredLive} 的维护在 {@link InsuranceHooks}。
 * 每个方法返回是否改了保单，调用方据此 setDirty / 改索引。
 */
public final class InsuranceLineage {

    private InsuranceLineage() {}

    /** 投保成功：追踪这条保管记录。 */
    public static void onInsured(HullInsurancePolicy pol, UUID storageId) {
        pol.storageId = storageId;
        pol.liveShipId = 0L;
        pol.gone = false;
        pol.foreignBlocks = 0;
        pol.selfBlocks = 0;
    }

    /** 出库放出成功：追踪的记录变成世界上的新船。 */
    public static boolean onRetrieved(HullInsurancePolicy pol, UUID storageId, long newShipId) {
        if (pol == null || storageId == null || newShipId <= 0L || !storageId.equals(pol.storageId)) return false;
        pol.liveShipId = newShipId;
        pol.storageId = null;
        pol.gone = false;
        pol.foreignBlocks = 0;
        pol.selfBlocks = 0;
        return true;
    }

    /** 本模组删掉了一条船：是追踪的船就记 gone（live 不清，留作审计）。 */
    public static boolean onModDeleted(HullInsurancePolicy pol, long shipId) {
        if (pol == null || shipId <= 0L || pol.liveShipId != shipId) return false;
        pol.gone = true;
        return true;
    }

    /** 追踪的船被收进库主库（入库、离线回收进库主库）：重新绑定到新记录，抵消 gone。 */
    public static boolean onStored(HullInsurancePolicy pol, long shipId, UUID newStorageId) {
        if (pol == null || shipId <= 0L || newStorageId == null || pol.liveShipId != shipId) return false;
        pol.storageId = newStorageId;
        pol.liveShipId = 0L;
        pol.gone = false;
        pol.foreignBlocks = 0;
        pol.selfBlocks = 0;
        return true;
    }

    /** 排障重放：同一条船换了 id，主人不变；累计数保留。 */
    public static boolean onRemapped(HullInsurancePolicy pol, long oldShipId, long newShipId) {
        if (pol == null || oldShipId <= 0L || newShipId <= 0L || pol.liveShipId != oldShipId) return false;
        pol.liveShipId = newShipId;
        pol.gone = false;
        return true;
    }

    /** 上架 / 过户 / 放弃动到投保的记录：保单作废。 */
    public static boolean voidsOn(HullInsurancePolicy pol, UUID storageId) {
        return pol != null && storageId != null && storageId.equals(pol.storageId);
    }

    /** 监听器收到某条船的事件时：保单有效且仍追踪这条船才计数，否则把索引项删掉。 */
    public enum Track { APPLY, DROP_INDEX }

    public static Track track(HullInsurancePolicy pol, long now, long targetShipId) {
        if (pol == null || !pol.isActive(now) || pol.gone || pol.liveShipId != targetShipId) return Track.DROP_INDEX;
        return Track.APPLY;
    }

    public static void addForeign(HullInsurancePolicy pol, double amount) {
        long add = Math.round(Math.max(0.0, amount));
        pol.foreignBlocks = (int) Math.min(Integer.MAX_VALUE, pol.foreignBlocks + add);
    }

    public static void addSelf(HullInsurancePolicy pol) {
        if (pol.selfBlocks < Integer.MAX_VALUE) pol.selfBlocks++;
    }

    /**
     * 外人判定（第 3 段 B 四行表，从上往下判，命中即返回）。
     *
     * @param isFriend     自己人 = 投保人 ∪ 投保人的伙伴 ∪ 伙伴表里有投保人的库主
     * @param attacker     攻击玩家，可为 null
     * @param attackerShip 攻击船 id，0 表示没有
     * @param targetShip   被打的投保船 id
     * @param claimOf      世界认领表：船 id → 主人，没有主人返回 null
     */
    public static boolean isOutsider(Predicate<UUID> isFriend, UUID attacker, long attackerShip, long targetShip,
                                     LongFunction<UUID> claimOf) {
        UUID shipOwner = attackerShip != 0L ? claimOf.apply(attackerShip) : null;
        // ① 自己人开火，或攻击船属于自己人（含目标船自己）
        if (attacker != null && isFriend.test(attacker)) return false;
        if (attackerShip != 0L && (attackerShip == targetShip || (shipOwner != null && isFriend.test(shipOwner)))) {
            return false;
        }
        // ② 没有攻击玩家、且攻击船没有主人：无主 AI（含玩家自己的伴随船、僚机、舰载机）。
        //    陌生玩家在无主船上开火不走这行，落到④（用户 2026-10-15 定）。
        if (attacker == null && attackerShip != 0L && shipOwner == null) return false;
        // ③ 来源不明
        if (attacker == null && attackerShip == 0L) return false;
        // ④ 陌生玩家，或陌生玩家的船
        return true;
    }
}
