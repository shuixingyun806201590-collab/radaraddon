package com.yourname.radaraddon.bench;

/**
 * PL-008 A0：FIGHT 期间收到的一条损伤/损失通知，排队到下一次采样再按顺序结算
 * （此时爆炸的那枚弹已从世界里消失，能对上号）。lost=true 为损失（reason 有值）。
 */
public record BenchAcmEvent(boolean lost, long target, long attacker, String sourceType, String kind,
                            double amount, String reason, int tick) {
}
