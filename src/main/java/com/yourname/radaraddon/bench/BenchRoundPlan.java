package com.yourname.radaraddon.bench;

import com.yourname.radaraddon.ai.acm.AcmGenome;

/**
 * 外部驱动（ACM 训练）给的一局：种子 + 每队的参数行与 ACM 开关。
 * genome 为 null = 该队不指定参数行；acm 为 TRUE/FALSE = 该队强制 ACM 新大脑/旧大脑，null = 跟 /radar_acm。
 * BenchRunner 在出生时按船号登记（AcmGenomes.assign），清场时撤销。label 只进状态行与日志。
 */
public record BenchRoundPlan(long seed, AcmGenome blueGenome, Boolean blueAcm, AcmGenome redGenome, Boolean redAcm,
                             String label) {}
