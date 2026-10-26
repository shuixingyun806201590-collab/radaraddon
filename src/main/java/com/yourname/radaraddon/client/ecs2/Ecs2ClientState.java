package com.yourname.radaraddon.client.ecs2;

import com.yourname.radaraddon.ecs2.Ecs2Frame;
import com.yourname.radaraddon.ecs2.Ecs2Hud;
import net.minecraft.core.BlockPos;

/** Latest ECS-2 frame (open console) and HUD picture (aboard), with receive times. Client only. */
public final class Ecs2ClientState {
    private static BlockPos framePos;
    private static Ecs2Frame frame = Ecs2Frame.empty();
    private static long frameNanos;
    private static BlockPos hudPos;
    private static Ecs2Hud hud;
    private static long hudNanos;

    private Ecs2ClientState() {}

    public static void frame(BlockPos pos, Ecs2Frame f) {
        framePos = pos;
        frame = f == null ? Ecs2Frame.empty() : f;
        frameNanos = System.nanoTime();
    }

    public static Ecs2Frame frameFor(BlockPos pos) {
        return pos != null && pos.equals(framePos) ? frame : null;
    }

    public static long frameAgeTicks() {
        return frameNanos == 0 ? Long.MAX_VALUE : (System.nanoTime() - frameNanos) / 50_000_000L;
    }

    public static void hud(BlockPos pos, Ecs2Hud h) {
        hudPos = pos;
        hud = h;
        hudNanos = System.nanoTime();
    }

    /** HUD picture younger than 1.5 s, or null. */
    public static Ecs2Hud freshHud() {
        if (hud == null || System.nanoTime() - hudNanos > 1_500_000_000L) return null;
        return hud;
    }

    public static BlockPos hudConsole() {
        return hudPos;
    }

    public static void clear() {
        framePos = null;
        frame = Ecs2Frame.empty();
        hud = null;
        hudPos = null;
        frameNanos = hudNanos = 0;
    }
}
