package com.yourname.radaraddon.radionet;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * 米露"不破坏"窗口表（PL-014 R1-4）。顶层类，禁止做成 EventBus 内部类。
 * <p>
 * 每个窗口归属一个任务：任务被取消并退款时窗口一并撤销，不能"退了券还留着护盾"。
 * 窗口语义（区内一切爆炸不掉块）待用户拍板 D2，这里只修归属。
 */
public final class MiluStrikeZones {

    private static final List<MiluStrikeZone> ZONES = new ArrayList<>();

    private MiluStrikeZones() {}

    /** 为任务开窗；同一任务重复开窗时先撤旧窗。 */
    public static MiluStrikeZone open(MiluStrikeJob job, ResourceKey<Level> dim, Vec3 center, double radius, long untilTick) {
        MiluStrikeZone z = new MiluStrikeZone(dim, center, radius, untilTick);
        synchronized (ZONES) {
            if (job != null && job.zone != null) ZONES.remove(job.zone);
            ZONES.add(z);
        }
        if (job != null) job.zone = z;
        return z;
    }

    /** 撤销任务的窗口（取消退款、登出退款）。 */
    public static void revoke(@Nullable MiluStrikeJob job) {
        if (job == null || job.zone == null) return;
        synchronized (ZONES) {
            ZONES.remove(job.zone);
        }
        job.zone = null;
    }

    public static boolean protects(ResourceKey<Level> dim, Vec3 pos, long now) {
        if (dim == null || pos == null) return false;
        synchronized (ZONES) {
            for (MiluStrikeZone z : ZONES) {
                if (z.untilTick < now) continue;
                if (z.covers(dim, pos)) return true;
            }
        }
        return false;
    }

    public static void expire(ResourceKey<Level> dim, long now) {
        synchronized (ZONES) {
            Iterator<MiluStrikeZone> it = ZONES.iterator();
            while (it.hasNext()) {
                MiluStrikeZone z = it.next();
                if (z.dim != null && z.dim.equals(dim) && z.untilTick < now) it.remove();
            }
        }
    }

    public static int size() {
        synchronized (ZONES) {
            return ZONES.size();
        }
    }
}
