package com.yourname.radaraddon.munition.runtime;

public final class MunitionMetrics {
    public final MunitionTiming physics=new MunitionTiming(), collision=new MunitionTiming(), total=new MunitionTiming();
    public long steps, duplicateTicks, unknownTerrainTicks, approximateTicks, impacts, transitions, invalidSteps;
    public long sentSnapshots, sentBatches, spawnAdmissions, spawnAdmissionOverflow;
    public long noDataWaits, preciseWaits, shipWaits, eventWaits, fluidEntries;
    public long waitTimeouts, eventTimeouts;
    public String report(int active, int virtual, int unread) {
        return String.format(java.util.Locale.ROOT,
            "逻辑弹=%d 虚拟=%d 隔离存档=%d; 样本=%d; p95(ms)物理=%.3f 碰撞=%.3f 全链=%.3f p99=%.3f; 推进=%d 地形等待=%d 近似续飞=%d 切换=%d 引爆=%d 数值失败=%d; 等待细分=缺数据%d/精确区%d/船体%d/事件%d 入水%d 超时隔离%d 事件降级%d; 同步=%d/%d批",
            active,virtual,unread,total.size(),physics.percentile(.95),collision.percentile(.95),total.percentile(.95),total.percentile(.99),steps,unknownTerrainTicks,approximateTicks,transitions,impacts,invalidSteps,noDataWaits,preciseWaits,shipWaits,eventWaits,fluidEntries,waitTimeouts,eventTimeouts,sentSnapshots,sentBatches);
    }
}
