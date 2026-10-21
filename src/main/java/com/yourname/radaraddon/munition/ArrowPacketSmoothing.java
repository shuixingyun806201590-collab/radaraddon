package com.yourname.radaraddon.munition;

import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.munitions.WeaponFxGate;
import net.minecraft.world.entity.Entity;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Client smoothing for directly fired rounds (vanilla-tracked arrows) when the server drops TPS (user 10-21).
 * At full TPS position packets arrive every client tick and vanilla prediction is kept. When they arrive further
 * apart, prediction runs ahead and the next packet pulls the round back; then the display interpolates between the
 * last two server positions instead (about one server tick behind) and holds at the newest one if the server stalls.
 * Runtime-managed rounds are left to MunitionDisplay. Client thread only.
 */
public final class ArrowPacketSmoothing {
    private ArrowPacketSmoothing() {}
    static final double SLOW_GAP = 1.35, GAP_FOLLOW = 0.25, JUMP_SQ = 256.0;
    private static final Map<Entity, ArrowPacketTrack> TRACKS = new WeakHashMap<>();

    static boolean applies(Entity e) {
        return e != null && e.level() != null && e.level().isClientSide() && WeaponFxGate.isOurWeapon(e)
                && BreadMissileVsSafety.isMunition(e)
                && !com.yourname.radaraddon.munition.runtime.net.MunitionClientBridge.tracked(e.getUUID());
    }

    /** A position packet (lerpTo) for this round. */
    public static void onPacket(Entity e, double x, double y, double z, boolean teleport) {
        if (!applies(e)) return;
        ArrowPacketTrack t = TRACKS.computeIfAbsent(e, k -> new ArrowPacketTrack());
        int now = e.tickCount;
        if (t.seen) {
            int gap = now - t.lastPacketTick;
            if (gap > 0) t.gap += (Math.min(10, gap) - t.gap) * GAP_FOLLOW;
        }
        double jx = x - t.lx, jy = y - t.ly, jz = z - t.lz;
        if (!t.seen || teleport || jx * jx + jy * jy + jz * jz > JUMP_SQ) {
            t.px = x; t.py = y; t.pz = z; t.showing = false;
        } else {
            t.px = t.lx; t.py = t.ly; t.pz = t.lz;
        }
        t.lx = x; t.ly = y; t.lz = z;
        t.lastPacketTick = now;
        t.seen = true;
    }

    /** End of the client entity tick. */
    public static void afterTick(Entity e) {
        // Single player runs this hook on the server thread too: never touch the client-thread map there.
        if (e == null || e.level() == null || !e.level().isClientSide()) return;
        ArrowPacketTrack t = TRACKS.get(e);
        if (t == null || !t.seen || !applies(e)) return;
        if (t.gap < SLOW_GAP) { t.showing = false; return; }          // server keeps up: vanilla prediction
        double f = Math.max(0.0, Math.min(1.0, (e.tickCount - t.lastPacketTick) / t.gap));
        double x = t.px + (t.lx - t.px) * f, y = t.py + (t.ly - t.py) * f, z = t.pz + (t.lz - t.pz) * f;
        double ox = t.showing ? t.dx : e.xo, oy = t.showing ? t.dy : e.yo, oz = t.showing ? t.dz : e.zo;
        e.setPos(x, y, z);
        e.xo = ox; e.yo = oy; e.zo = oz;
        e.xOld = ox; e.yOld = oy; e.zOld = oz;
        t.dx = x; t.dy = y; t.dz = z;
        t.showing = true;
    }
}
