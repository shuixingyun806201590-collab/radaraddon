package com.yourname.radaraddon.shipyard;

import com.yourname.radaraddon.vs2.ShipPresence;

/**
 * 理赔判定（EW-06 第 3 段 D），纯函数。按顺序判，命中即返回；默认拒，只有"被外人打掉且已不在"才赔。
 */
public final class InsuranceClaimRule {

    private InsuranceClaimRule() {}

    public static InsuranceVerdict judge(InsuranceClaimInput in) {
        if (in.sid() == null && in.live() == 0L && !in.gone() && in.foreignBlocks() == 0) {
            return InsuranceVerdict.REFUSE_LEGACY;
        }
        if (in.sidStored()) return InsuranceVerdict.REFUSE_STORED;
        if (in.live() == 0L) return InsuranceVerdict.REFUSE_NEVER_OUT;
        if (in.gone()) return InsuranceVerdict.REFUSE_REMOVED;
        if (in.liveStored()) return InsuranceVerdict.REFUSE_STORED_AGAIN;
        if (in.presence() == null || in.presence() == ShipPresence.UNKNOWN) return InsuranceVerdict.REFUSE_UNKNOWN;
        if (in.presence() == ShipPresence.PRESENT) return InsuranceVerdict.REFUSE_EXISTS;
        int blocks = Math.max(0, in.blocks());
        if (in.selfBlocks() > ceil(blocks, ShipYardConfig.INSURE_MAX_SELF_SALVAGE)) {
            return InsuranceVerdict.REFUSE_SELF_SALVAGE;
        }
        if (in.foreignBlocks() < ceil(blocks, ShipYardConfig.INSURE_MIN_OUTSIDER_FRACTION)) {
            return InsuranceVerdict.REFUSE_NO_COMBAT;
        }
        return InsuranceVerdict.ALLOW;
    }

    /** 判定前要不要查 VS 船表：前五条规则已经拒了就不查（省一次全表查询）。 */
    public static boolean needsPresence(HullInsurancePolicy pol, boolean sidStored, boolean liveStored) {
        if (pol == null) return false;
        if (pol.storageId == null && pol.liveShipId == 0L && !pol.gone && pol.foreignBlocks == 0) return false;
        return !sidStored && pol.liveShipId != 0L && !pol.gone && !liveStored;
    }

    static int ceil(int blocks, double fraction) {
        return (int) Math.ceil(blocks * fraction - 1e-9);
    }
}
