package com.yourname.radaraddon.ew;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** 每舰一台生效吊舱的运行态。顶层类，禁止内部 record。 */
public final class EwShipState {
    public static final int GHOST_N = 8;
    public static final int FLAG_DF = 1;
    public static final int FLAG_BEAM = 2;
    public static final int FLAG_SPOOF = 4;
    public static final int FLAG_HDN = 8;

    public long shipId;
    public BlockPos podPos = BlockPos.ZERO;
    public EwMode mode = EwMode.OFF;
    public int fe;
    public int feCap;
    public int bestPodFe;
    public float effect = 1f;
    public boolean hasDesignate;
    public Vec3 designate = Vec3.ZERO;
    public long designateShip;
    public long decoyId;
    public Vec3 decoyPos = Vec3.ZERO;
    public Vec3 decoyVel = Vec3.ZERO;
    public long updatedTick;
    /** 聚合完成后，每舰每游戏 tick 只执行一次效果状态机。 */
    public long effectsTick = Long.MIN_VALUE;
    public boolean hasCue;
    public float cueDeg;
    public boolean previousHasCue;
    public float previousCueDeg;
    public int dfTicks;
    public int dfNeed;
    public byte dfKind;
    public long dfShip;
    public Vec3 dfGuess = Vec3.ZERO;
    public boolean beamLive;
    public boolean spoofLive;
    public boolean hdnHold;
    public final long[] decoyIds = new long[GHOST_N];

    public boolean powered() {
        return fe > 0 && mode != EwMode.OFF;
    }

    public int jamRemainSec() {
        int drain = mode == null ? 0 : mode.fePerTick();
        if (drain <= 0) return 0;
        return Math.max(0, fe / drain / 20);
    }

    public int dfPct() {
        if (dfNeed <= 0) return 0;
        return Math.max(0, Math.min(100, dfTicks * 100 / dfNeed));
    }

    public byte flags() {
        int f = 0;
        if (dfNeed > 0 && dfTicks < dfNeed && hasCue) f |= FLAG_DF;
        if (beamLive) f |= FLAG_BEAM;
        if (spoofLive) f |= FLAG_SPOOF;
        if (hdnHold) f |= FLAG_HDN;
        return (byte) f;
    }

    public EwPodSnap snap() {
        int fePct = feCap <= 0 ? 0 : (int) Math.round(100.0 * fe / (double) feCap);
        return new EwPodSnap(true, mode, fePct, EwEffectiveness.pct(effect),
                hasDesignate, designate.x, designate.y, designate.z,
                hasCue, cueDeg, dfPct(), jamRemainSec(), flags());
    }
}
