package com.yourname.radaraddon.ai;

import java.util.UUID;

/**
 * 一枚冲本船来、还没丢锁的反辐射弹。顶层 record（AI tick 与玩家提示都会存它）。
 *
 * @param missileUuid 导弹在 {@code ActiveMissileIndex} 里的 id
 * @param distance    到本船的距离（格）
 * @param sector8     与玩家 RWR 同一套 {@code RwrScan.sector8}
 * @param etaTicks    预计到达拍数（不靠近时取 {@link AiArmThreat#ETA_CAP}）
 */
public record ArmThreat(UUID missileUuid, double distance, int sector8, int etaTicks) {
}
