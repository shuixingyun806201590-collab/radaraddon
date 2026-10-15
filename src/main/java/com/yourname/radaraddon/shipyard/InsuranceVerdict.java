package com.yourname.radaraddon.shipyard;

/** 理赔判定结果。除 {@link #ALLOW} 外都是拒赔，文案直接发给玩家。 */
public enum InsuranceVerdict {
    REFUSE_LEGACY("§e旧保单无法核对原船，已作废并退回保费"),
    REFUSE_STORED("§c原船仍在保管库或市场"),
    REFUSE_NEVER_OUT("§c原船没有出库"),
    REFUSE_REMOVED("§c原船已被入库、回收或系统移除，本保单不能理赔"),
    REFUSE_STORED_AGAIN("§c原船已被收回保管库或无主池"),
    REFUSE_UNKNOWN("§e暂时无法确认原船状态，稍后再试"),
    REFUSE_EXISTS("§c原船仍在世界中"),
    REFUSE_SELF_SALVAGE("§c原船有大量方块被自行拆走"),
    REFUSE_NO_COMBAT("§c没有原船被其他玩家击毁的记录"),
    ALLOW("");

    public final String message;

    InsuranceVerdict(String message) {
        this.message = message;
    }

    public boolean allowed() {
        return this == ALLOW;
    }
}
