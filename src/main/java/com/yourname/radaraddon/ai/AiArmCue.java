package com.yourname.radaraddon.ai;

import net.minecraft.world.phys.Vec3;

/**
 * 反辐射选源的交接。guess 只在测向驻留满时非 null，精度与玩家吊舱 designate 相同。
 */
public record AiArmCue(boolean localized, double bearingDeg, long emitterShipId, Vec3 guess) {
}
