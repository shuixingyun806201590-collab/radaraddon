package com.yourname.radaraddon.ecs2;

import java.util.Arrays;

/**
 * Player doctrine for one ECS console. Saved as one optional int-array NBT key and sent as the same
 * array, so the save format and the wire format cannot drift. Every value is clamped on decode.
 * <p>Zones (blocks from the console): outer = fleet SAM against air platforms, mid = VLS interceptor
 * (capped at the interceptor seeker range), inner = CIWS / RCWS.
 */
public final class EcsDoctrine {
    public static final int VERSION = 1;
    public static final int LENGTH = 22;
    /** VLS interceptor seeker range: ApsInterceptorGuidance.MAX_SEEK_M (lock is dropped beyond it). */
    public static final int VLS_SEEK_LIMIT = 400;
    public static final int CIWS_RANGE = 180;
    public static final int OUTER_MAX = 12000;

    public static final int PRESET_CONSERVE = 0, PRESET_STANDARD = 1, PRESET_MAX = 2, PRESET_CUSTOM = 3;
    public static final String[] PRESET_LABELS = {"保守省弹", "标准", "全力拦截", "自定义"};

    public int preset = PRESET_STANDARD;
    public final EcsResponse[] response = new EcsResponse[EcsThreatClass.COUNT];
    public int outerR = 6000, midR = 380, innerR = CIWS_RANGE;
    public int shots = 1;
    public boolean shootLookShoot = true;
    public int reserve = 2;
    public EcsPriority priority = EcsPriority.TTI;
    public EcsWeaponsStatus status = EcsWeaponsStatus.TIGHT;
    public int protectR = 0;
    public int autoConfirmSec = 0;
    public boolean ciwsAlwaysAuto = true;
    public int kindMask = 0b1111;

    public EcsDoctrine() {
        apply(PRESET_STANDARD);
    }

    public static EcsDoctrine preset(int id) {
        EcsDoctrine d = new EcsDoctrine();
        d.apply(id);
        return d;
    }

    public EcsResponse response(EcsThreatClass c) {
        return c == null ? EcsResponse.IGNORE : response[c.code];
    }

    public boolean kindEnabled(EcsShooterKind k) {
        return (kindMask & k.bit()) != 0;
    }

    /** Built-in presets; keeps mode-independent player choices (protect radius, timeout, CIWS auto). */
    public void apply(int id) {
        EcsResponse ms = EcsResponse.MISSILE_THEN_GUN, gun = EcsResponse.GUN_ONLY;
        switch (id) {
            case PRESET_CONSERVE -> {
                set(ms, ms, gun, gun, gun, gun, gun, EcsResponse.IGNORE);
                outerR = 4000; midR = 300; innerR = CIWS_RANGE;
                shots = 1; shootLookShoot = true; reserve = 4;
                priority = EcsPriority.TTI; status = EcsWeaponsStatus.TIGHT;
            }
            case PRESET_MAX -> {
                EcsResponse sv = EcsResponse.SALVO;
                set(sv, sv, sv, ms, gun, ms, ms, EcsResponse.IGNORE);
                outerR = 9000; midR = VLS_SEEK_LIMIT; innerR = CIWS_RANGE;
                shots = 2; shootLookShoot = false; reserve = 0;
                priority = EcsPriority.VALUE; status = EcsWeaponsStatus.FREE;
            }
            default -> {
                set(ms, ms, ms, ms, gun, gun, EcsResponse.MISSILE_ONLY, EcsResponse.IGNORE);
                outerR = 6000; midR = 380; innerR = CIWS_RANGE;
                shots = 1; shootLookShoot = true; reserve = 2;
                priority = EcsPriority.TTI; status = EcsWeaponsStatus.TIGHT;
                id = PRESET_STANDARD;
            }
        }
        kindMask = 0b1111;
        preset = id;
    }

    private void set(EcsResponse... r) {
        for (int i = 0; i < EcsThreatClass.COUNT; i++) response[i] = r[i];
    }

    public int[] encode() {
        int[] a = new int[LENGTH];
        int i = 0;
        a[i++] = VERSION;
        a[i++] = preset;
        for (EcsResponse r : response) a[i++] = r.code;
        a[i++] = outerR; a[i++] = midR; a[i++] = innerR;
        a[i++] = shots; a[i++] = shootLookShoot ? 1 : 0; a[i++] = reserve;
        a[i++] = priority.code; a[i++] = status.code; a[i++] = protectR;
        a[i++] = autoConfirmSec; a[i++] = ciwsAlwaysAuto ? 1 : 0; a[i] = kindMask;
        return a;
    }

    /** Lenient: wrong length / version gives the standard preset; every field is clamped. */
    public static EcsDoctrine decode(int[] a) {
        EcsDoctrine d = new EcsDoctrine();
        if (a == null || a.length != LENGTH || a[0] != VERSION) return d;
        int i = 1;
        d.preset = clamp(a[i++], 0, PRESET_CUSTOM);
        for (int c = 0; c < EcsThreatClass.COUNT; c++) d.response[c] = EcsResponse.fromCode(a[i++]);
        d.outerR = a[i++]; d.midR = a[i++]; d.innerR = a[i++];
        d.shots = a[i++]; d.shootLookShoot = a[i++] != 0; d.reserve = a[i++];
        d.priority = EcsPriority.fromCode(a[i++]); d.status = EcsWeaponsStatus.fromCode(a[i++]);
        d.protectR = a[i++]; d.autoConfirmSec = a[i++]; d.ciwsAlwaysAuto = a[i++] != 0; d.kindMask = a[i];
        d.sanitize();
        return d;
    }

    /** Zones nest inner < mid <= VLS limit, mid < outer; counts within their documented ranges. */
    public EcsDoctrine sanitize() {
        innerR = clamp(innerR, 40, CIWS_RANGE + 120);
        midR = clamp(midR, Math.min(VLS_SEEK_LIMIT, innerR + 20), VLS_SEEK_LIMIT);
        outerR = clamp(outerR, midR + 100, OUTER_MAX);
        shots = clamp(shots, 1, 3);
        reserve = clamp(reserve, 0, 16);
        protectR = clamp(protectR, 0, 2000);
        autoConfirmSec = clamp(autoConfirmSec, 0, 30);
        kindMask &= 0b1111;
        for (int c = 0; c < EcsThreatClass.COUNT; c++) if (response[c] == null) response[c] = EcsResponse.IGNORE;
        // Friendly / non-threat is never engaged whatever the array says.
        response[EcsThreatClass.FRIENDLY.code] = EcsResponse.IGNORE;
        return this;
    }

    public EcsDoctrine copy() {
        return decode(encode());
    }

    @Override public boolean equals(Object o) {
        return o instanceof EcsDoctrine d && Arrays.equals(encode(), d.encode());
    }

    @Override public int hashCode() {
        return Arrays.hashCode(encode());
    }

    static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
