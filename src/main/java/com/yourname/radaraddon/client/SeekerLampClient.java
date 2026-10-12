package com.yourname.radaraddon.client;

import com.yourname.radaraddon.guidance.SeekerLampSnap;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** 客户端灯语缓存。GUI 磷光灯读取，不进世界渲染。 */
public final class SeekerLampClient {
    private static final List<SeekerLampSnap> LAMPS = new ArrayList<>();
    private static final SeekerLampSnap NONE = new SeekerLampSnap(0, (byte) 0);
    private static byte aggregate;
    private static long lastMs;

    private SeekerLampClient() {}

    public static void apply(List<SeekerLampSnap> lamps) {
        LAMPS.clear();
        byte agg = 0;
        if (lamps != null) {
            for (SeekerLampSnap s : lamps) {
                if (s == null) continue;
                LAMPS.add(s);
                agg |= s.flags;
            }
        }
        aggregate = agg;
        lastMs = System.currentTimeMillis();
    }

    public static boolean stale() {
        return System.currentTimeMillis() - lastMs > 1500L;
    }

    public static List<SeekerLampSnap> lamps() {
        if (stale()) {
            return Collections.emptyList();
        }
        return LAMPS;
    }

    public static int count() {
        return lamps().size();
    }

    public static int countPb() {
        int n = 0;
        for (SeekerLampSnap s : lamps()) {
            if (s.pb()) n++;
        }
        return n;
    }

    /** 齐射时三盏灯跟焦点弹：优先 CIC 选中壳（UUID.hashCode），否则 PB>STT>DL。 */
    public static SeekerLampSnap focus(int preferEntityId) {
        if (stale() || LAMPS.isEmpty()) {
            return NONE;
        }
        if (preferEntityId != 0) {
            for (SeekerLampSnap s : LAMPS) {
                if (s.entityId == preferEntityId) {
                    return s;
                }
            }
        }
        SeekerLampSnap best = LAMPS.get(0);
        int bestRank = rank(best.flags);
        for (int i = 1; i < LAMPS.size(); i++) {
            SeekerLampSnap s = LAMPS.get(i);
            int r = rank(s.flags);
            if (r > bestRank) {
                best = s;
                bestRank = r;
            }
        }
        return best;
    }

    /**
     * CIC 选中弹的 id 是 {@code UUID.hashCode()}，对不上 {@code entity.getId()}。
     * 在客户端世界里把灯包 entityId 对上选中壳。
     */
    public static SeekerLampSnap focusForCic(int shellHash) {
        if (stale() || LAMPS.isEmpty()) {
            return NONE;
        }
        if (shellHash != 0) {
            var level = Minecraft.getInstance().level;
            if (level != null) {
                for (SeekerLampSnap s : LAMPS) {
                    Entity e = level.getEntity(s.entityId);
                    if (e != null && e.getUUID().hashCode() == shellHash) {
                        return s;
                    }
                }
            }
        }
        return focus(0);
    }

    public static byte flags() {
        if (stale()) {
            return 0;
        }
        return aggregate;
    }

    public static boolean dl() {
        return focus(0).dl();
    }

    public static boolean stt() {
        return focus(0).stt();
    }

    public static boolean pb() {
        return focus(0).pb();
    }

    public static boolean gSat() {
        return focus(0).gSat();
    }

    private static int rank(byte f) {
        int r = 0;
        if ((f & SeekerLampSnap.PB) != 0) r += 40;
        if ((f & SeekerLampSnap.STT) != 0) r += 30;
        if ((f & SeekerLampSnap.DL) != 0) r += 20;
        if ((f & SeekerLampSnap.G) != 0) r += 1;
        return r;
    }
}
