package com.yourname.radaraddon.firecontrol;

/**
 * CCRP 投放解算结果。必须独立顶层类：挂在 {@link BombReleaseSolver} 上的内部 record
 * 会在 Forge {@code ModuleClassLoader} 下变成 {@code ClassNotFoundException}，
 * 机载火控 tick 直接打崩服务端。
 */
public final class BombReleaseResult {
    public final float desiredAlt;
    public final float desiredHdg;
    public final float pitchLo;
    public final float pitchHi;
    public final float tRelSec;
    public final boolean inBasket;
    public final String cue;
    public final float hdgErr;
    public final float altErr;
    public final float altNow;
    public final float rangeHoriz;

    public BombReleaseResult(
            float desiredAlt,
            float desiredHdg,
            float pitchLo,
            float pitchHi,
            float tRelSec,
            boolean inBasket,
            String cue,
            float hdgErr,
            float altErr,
            float altNow,
            float rangeHoriz
    ) {
        this.desiredAlt = desiredAlt;
        this.desiredHdg = desiredHdg;
        this.pitchLo = pitchLo;
        this.pitchHi = pitchHi;
        this.tRelSec = tRelSec;
        this.inBasket = inBasket;
        this.cue = cue != null ? cue : "";
        this.hdgErr = hdgErr;
        this.altErr = altErr;
        this.altNow = altNow;
        this.rangeHoriz = rangeHoriz;
    }

    public static BombReleaseResult empty() {
        return new BombReleaseResult(0, 0, -15.0f, -8.0f, 0, false, "", 0, 0, 0, 0);
    }

    public float desiredAlt() {
        return desiredAlt;
    }

    public float desiredHdg() {
        return desiredHdg;
    }

    public float pitchLo() {
        return pitchLo;
    }

    public float pitchHi() {
        return pitchHi;
    }

    public float tRelSec() {
        return tRelSec;
    }

    public boolean inBasket() {
        return inBasket;
    }

    public String cue() {
        return cue;
    }

    public float hdgErr() {
        return hdgErr;
    }

    public float altErr() {
        return altErr;
    }

    public float altNow() {
        return altNow;
    }

    public float rangeHoriz() {
        return rangeHoriz;
    }
}
