package com.yourname.radaraddon.shipyard;

import com.yourname.radaraddon.vs2.ShipPresence;

import java.util.UUID;

/**
 * 理赔判定的全部输入。保单 5 个追踪字段 + 船体方块数 + 三项查询结果。
 *
 * @param sidStored  任何玩家库（含已上架）里有 {@code storageId == sid}
 * @param liveStored 任何玩家库、上架、无主池里有 {@code blueprint.sourceShipId == live}
 * @param presence   VS 全部船表里有没有 live；live 为 0 或前面规则已拒时可传 ABSENT
 */
public record InsuranceClaimInput(UUID sid, long live, boolean gone, int foreignBlocks, int selfBlocks,
                                  int blocks, boolean sidStored, boolean liveStored, ShipPresence presence) {

    public static InsuranceClaimInput of(HullInsurancePolicy pol, boolean sidStored, boolean liveStored,
                                         ShipPresence presence) {
        return new InsuranceClaimInput(pol.storageId, pol.liveShipId, pol.gone, pol.foreignBlocks,
                pol.selfBlocks, pol.blocks, sidStored, liveStored, presence);
    }
}
