package com.yourname.radaraddon.shipyard;

import com.yourname.radaraddon.vs2.ShipPresence;

/**
 * 理赔流程（EW-06 第 3 段 E）。世界与存档操作经 {@link Ports} 注入，测试可以记录每一步。
 * 理赔不删任何船：Ports 里没有删船能力。
 */
public final class InsuranceClaimFlow {

    private InsuranceClaimFlow() {}

    public interface Ports {
        boolean sidStored(java.util.UUID storageId);

        boolean liveStored(long shipId);

        ShipPresence presence(long shipId);

        /** 世界绑定名额还够不够放一条新船。 */
        boolean canBind();

        /** 放出空仓船体，返回新船 id；没放出返回 0。抛异常表示可能留下半条船。 */
        long deployHull();

        void bindNew(long newShipId);

        /** 消耗保单：作废保单、记冷却。 */
        void consumePolicy();

        /** 只作废保单，不退费。 */
        void voidPolicy();

        void refundPremium(int amount);

        void audit(String detail);
    }

    public record Outcome(InsuranceVerdict verdict, long newShipId, String message) {}

    public static Outcome run(HullInsurancePolicy pol, Ports ports) {
        boolean sidStored = pol.storageId != null && ports.sidStored(pol.storageId);
        boolean liveStored = pol.liveShipId != 0L && !sidStored && ports.liveStored(pol.liveShipId);
        ShipPresence presence = InsuranceClaimRule.needsPresence(pol, sidStored, liveStored)
                ? ports.presence(pol.liveShipId) : ShipPresence.ABSENT;
        InsuranceVerdict v = InsuranceClaimRule.judge(InsuranceClaimInput.of(pol, sidStored, liveStored, presence));
        if (v == InsuranceVerdict.REFUSE_LEGACY) {
            int premium = pol.premium;
            // 先作废、再退费：退费中途出错也不会留下一张还能退第二次的保单。
            ports.voidPolicy();
            ports.refundPremium(premium);
            ports.audit("旧保单作废并退保费 " + premium);
            return new Outcome(v, 0L, v.message);
        }
        if (!v.allowed()) return new Outcome(v, 0L, v.message);
        if (!ports.canBind()) {
            return new Outcome(v, 0L, "§c世界绑定已满，请先入库或解绑一艘再理赔（保单未消耗）");
        }
        long newId;
        try {
            newId = ports.deployHull();
        } catch (RuntimeException e) {
            // 中途异常可能留下半条船：作废保单防重复放出，审计、提示管理员，不自动重试。
            ports.voidPolicy();
            ports.audit("理赔放出异常，可能留下半条船，需管理员核查：" + e);
            return new Outcome(v, 0L, "§c理赔放出异常，保单已冻结，请联系管理员核查");
        }
        if (newId <= 0L) return new Outcome(v, 0L, "§c放出失败，保单未消耗");
        ports.bindNew(newId);
        ports.consumePolicy();
        ports.audit("理赔放出 #" + newId);
        return new Outcome(v, newId, "§a理赔完成：空仓船体 #" + newId + " 已放出并绑定");
    }
}
