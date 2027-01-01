package com.yourname.radaraddon.company.strike;

import com.yourname.radaraddon.campaign.city.CityHeights;
import com.yourname.radaraddon.campaign.city.CityPlan;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** 一张侦察照片的冲洗任务：服务端线程采已加载区块 → 工作线程合成 → 回主线程入合同。 */
public final class StrikePhotoJob {

    public final int generation;
    final long expiresNanos = System.nanoTime() + 15_000_000_000L;
    int age;
    volatile boolean expired;
    public final UUID companyId;
    public final UUID contractId;
    public final StrikeTarget target;
    public final StrikePhotoInput input;
    public final StrikePhotoCollector collector;
    public final CityHeights heights;
    public final CompletableFuture<CityPlan> plan;
    public final int fallbackGround;
    /** 0 采集中，1 合成中，2 完成。 */
    public volatile int stage;
    public volatile byte[] packed;
    public volatile String error;
    public volatile boolean housesDrawn;
    /** 诊断：城市规划拿到没有、为什么没有；照片像素统计。 */
    public volatile String planNote = "";
    public volatile String stats = "";

    public StrikePhotoJob(int generation, UUID companyId, UUID contractId, StrikeTarget target, StrikePhotoInput input,
                          CityHeights heights, CompletableFuture<CityPlan> plan, int fallbackGround) {
        this.generation = generation;
        this.companyId = companyId;
        this.contractId = contractId;
        this.target = target;
        this.input = input;
        this.collector = new StrikePhotoCollector(input);
        this.heights = heights;
        this.plan = plan;
        this.fallbackGround = fallbackGround;
    }
}
