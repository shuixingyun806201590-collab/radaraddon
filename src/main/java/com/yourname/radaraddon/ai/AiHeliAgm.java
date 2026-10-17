package com.yourname.radaraddon.ai;

import com.yourname.radaraddon.deadlystrike.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** Helicopter AGM uses the same physical mounts and optical prerequisites as every other AI. */
public final class AiHeliAgm {
    public static final int SALVO = 2, GAP_TICKS = 20, COOL_TICKS = 160;
    public static final double MIN_HORIZ = 220, MAX_HORIZ = 900;
    public void reset() { /* Reload never creates ammunition. Stock lives in the physical mount. */ }
    public int ammo(ServerLevel level, long ship) {
        int total = 0;
        for (DsWeaponSlot slot : DsLoadoutScan.of(level, ship).slots)
            if ((slot.agm() || slot.rackKind == 0 || slot.rackKind == 1) && slot.loaded && slot.ammunition > 0) total += slot.ammunition;
        return total;
    }
    public boolean tick(ServerLevel level, Object ship, BlockPos brain, long host, long target,
            double x, double y, double z) {
        return target > 0 && (DsFireGate.tryAgmMounted(level, brain, target)
                || DsFireGate.tryLaserMounted(level, brain, target, false));
    }
}
