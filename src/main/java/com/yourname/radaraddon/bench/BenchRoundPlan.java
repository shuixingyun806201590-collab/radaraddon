package com.yourname.radaraddon.bench;

import com.yourname.radaraddon.ai.acm.AcmGenome;

/**
 * 外部驱动（ACM 训练）给的一局：种子 + 每队的参数行与 ACM 开关。
 * genome 为 null = 该队不指定参数行；acm 为 TRUE/FALSE = 该队强制 ACM 新大脑/旧大脑，null = 跟 /radar_acm。
 * BenchRunner 在出生时按船号登记（AcmGenomes.assign），清场时撤销。label 只进状态行与日志。
 * openingGapM > 0：这一局两机开局水平间隔（米=格）；0 = 用场景原几何（普通 /radar_bench）。
 * perSide 1..3：这一局每队架数（训练 mix）；0 = 用场景原数量。
 * blueSlots/redSlots：每机自己的基因组（冠军互打）；null = 全队用该队 genome。
 */
public record BenchRoundPlan(long seed, AcmGenome blueGenome, Boolean blueAcm, AcmGenome redGenome, Boolean redAcm,
                             String label, double openingGapM, int perSide, AcmGenome[] blueSlots, AcmGenome[] redSlots) {
    public BenchRoundPlan(long seed, AcmGenome blueGenome, Boolean blueAcm, AcmGenome redGenome, Boolean redAcm,
                          String label) {
        this(seed, blueGenome, blueAcm, redGenome, redAcm, label, 0.0, 0, null, null);
    }

    public BenchRoundPlan(long seed, AcmGenome blueGenome, Boolean blueAcm, AcmGenome redGenome, Boolean redAcm,
                          String label, double openingGapM) {
        this(seed, blueGenome, blueAcm, redGenome, redAcm, label, openingGapM, 0, null, null);
    }
}
