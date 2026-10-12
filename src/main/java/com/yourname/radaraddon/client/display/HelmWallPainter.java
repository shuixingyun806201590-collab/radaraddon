package com.yourname.radaraddon.client.display;

import com.yourname.radaraddon.ship.AirshipForceBus;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

/** 墙屏驾驶台：动力 / 前进 / 转向 / 高度（中文）。 */
public final class HelmWallPainter {

    private static final float ALT_MIN = (float) AirshipForceBus.ALT_MIN;
    private static final float ALT_MAX = (float) AirshipForceBus.ALT_MAX;

    private HelmWallPainter() {}

    public static void paint(PixelCanvas c, @Nullable BlockPos anchor) {
        int s = c.size;
        c.fill(0, 0, s, s, 0xFF0A1014);

        Minecraft mc = Minecraft.getInstance();
        AirshipForceBus.Snapshot snap = null;
        long shipId = 0L;
        if (mc.level != null && anchor != null) {
            Object ship = VsPhysics.shipAt(mc.level, anchor);
            shipId = ship == null ? 0L : VS2ReflectionHelper.getShipId(ship);
            snap = AirshipForceBus.clientSnapshot(shipId);
        }

        CanvasMcFont.draw(c, "飞艇驾驶台", 8, 8, 0xFFE8F0F4, s - 16);
        if (snap == null) {
            CanvasMcFont.draw(c, "总线空闲 / 未连舰", 8, 24, 0xFFFF8866, s - 16);
            CanvasMcFont.draw(c, "放置旋翼（Create 可选）", 8, 42, 0xFF88AACC, s - 16);
            drawBars(c, 0f, 0f, 0f, 80f, 80f, false);
            return;
        }

        boolean hdg = AirshipForceBus.hasHeadingHold(shipId);
        boolean gyro = AirshipForceBus.hasActiveGyro(shipId);
        CanvasMcFont.draw(c, String.format("动力 %3.0f%%  桨 %d  AUTO %d  %s",
                snap.power * 100f, snap.rotors, snap.autoRotors,
                snap.altAuto ? "定高ON" : "定高OFF"),
                8, 22, 0xFF88FFAA, s - 16);
        String flags = (hdg ? "航向 " : "") + (gyro ? "陀螺 " : "") + (snap.boost ? "加力 " : "")
                + (snap.stabilize ? "扶正" : "");
        if (flags.isBlank()) flags = "—";
        String coll = snap.collective >= 0f
                ? String.format("桨距 %.0f%%", snap.collective * 100f) : "桨距本地";
        CanvasMcFont.draw(c, String.format("高度 %.0f→%.0f  %s  升力 %dkN",
                snap.currentAlt, snap.targetAlt, coll, Math.round(snap.liftKN)),
                8, 36, 0xFFAADDEE, s - 16);
        CanvasMcFont.draw(c, "状态 " + flags, 8, 48, 0xFFFFCC88, s - 16);
        drawBars(c, snap.thrustCmd, snap.pivotCmd, snap.power, snap.currentAlt, snap.targetAlt, snap.altAuto);
        c.fill(36, s - 28, s - 8, s - 18, 0xFF1A3040);
        CanvasMcFont.draw(c, "交战高度 +24", 40, s - 27, 0xFF88FFAA, s - 50);
        CanvasMcFont.draw(c, "条：油门/舵 | 高度 | 交战", 8, s - 14, 0xFF667788, s - 16);
    }

    private static void drawBars(PixelCanvas c, float thrust, float pivot, float power,
                                 float curAlt, float tgtAlt, boolean auto) {
        int s = c.size;
        int ax0 = 8;
        int ay0 = 62;
        int aw = 22;
        int ah = Math.max(40, s - 88);
        c.fill(ax0, ay0, ax0 + aw, ay0 + ah, 0xFF121820);
        int cy = ay0 + altToPx(curAlt, ah);
        int ty = ay0 + altToPx(tgtAlt, ah);
        c.fill(ax0 + 3, cy - 1, ax0 + aw - 3, cy + 2, 0xFF88FFAA);
        c.fill(ax0 + 5, ty - 1, ax0 + aw - 5, ty + 2, 0xFFFFCC66);
        if (auto) {
            c.fill(ax0, ay0 + ah + 2, ax0 + aw, ay0 + ah + 6, 0xFF3CFF9A);
        }

        int x0 = 36;
        int bw = Math.max(40, s - 44);
        int barY0 = 62;
        int barY1 = 88;
        int barH = 12;

        c.fill(x0, barY0, x0 + bw, barY0 + barH, 0xFF121820);
        int mid = x0 + bw / 2;
        c.fill(mid - 1, barY0, mid + 1, barY0 + barH, 0xFF445566);
        int tx = x0 + (int) ((Mth.clamp(thrust, -1f, 1f) + 1f) * 0.5f * bw);
        c.fill(Math.min(mid, tx), barY0 + 2, Math.max(mid, tx), barY0 + barH - 2, 0xFF3CFF9A);
        CanvasMcFont.draw(c, String.format("前进 %+3.0f%%", thrust * 100f), x0, barY0 - 10, 0xFF3CFF9A, bw);

        c.fill(x0, barY1, x0 + bw, barY1 + barH, 0xFF121820);
        c.fill(mid - 1, barY1, mid + 1, barY1 + barH, 0xFF445566);
        int px = x0 + (int) ((Mth.clamp(pivot, -1f, 1f) + 1f) * 0.5f * bw);
        c.fill(Math.min(mid, px), barY1 + 2, Math.max(mid, px), barY1 + barH - 2, 0xFF66CCFF);
        CanvasMcFont.draw(c, String.format("转向 %+3.0f%%", pivot * 100f), x0, barY1 - 10, 0xFF66CCFF, bw);

        int py = barY1 + 22;
        c.fill(x0, py, x0 + bw, py + 6, 0xFF121820);
        int pw = (int) (Mth.clamp(power, 0f, 1f) * bw);
        c.fill(x0, py, x0 + pw, py + 6, 0xFFFFCC66);
    }

    private static int altToPx(float y, int ah) {
        float t = (y - ALT_MIN) / (ALT_MAX - ALT_MIN);
        t = Mth.clamp(t, 0f, 1f);
        return (int) Math.round((1f - t) * (ah - 1));
    }

    @Nullable
    public static int[] hitControl(float u, float v, int contentSize) {
        if (contentSize <= 0) return null;
        int x = (int) (u * contentSize);
        int y = (int) (v * contentSize);
        if (y >= contentSize - 30 && y <= contentSize - 16 && x >= 36) {
            return new int[]{10, 0};
        }
        int ah = Math.max(40, contentSize - 88);
        int ay0 = 62;
        if (x >= 8 && x <= 30 && y >= ay0 && y <= ay0 + ah) {
            float t = 1f - (y - ay0) / (float) Math.max(1, ah - 1);
            float alt = ALT_MIN + t * (ALT_MAX - ALT_MIN);
            return new int[]{2, Math.round(alt * 10f)};
        }
        int bw = Math.max(40, contentSize - 44);
        int x0 = 36;
        if (x >= x0 && x <= x0 + bw) {
            float t = (x - x0) / (float) bw;
            int milli = Math.round(Mth.clamp(t * 2f - 1f, -1f, 1f) * 1000f);
            if (y >= 62 && y <= 74) return new int[]{0, milli};
            if (y >= 88 && y <= 100) return new int[]{1, milli};
        }
        return null;
    }
}
