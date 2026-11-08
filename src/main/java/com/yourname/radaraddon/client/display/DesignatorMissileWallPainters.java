package com.yourname.radaraddon.client.display;

import com.yourname.radaraddon.block.entity.CoordinateDesignatorBlockEntity;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * 墙屏全屏：垂发卫星 / 导弹跟踪（数据 HUD，无 GPU 实景）。
 */
public final class DesignatorMissileWallPainters {

    private DesignatorMissileWallPainters() {}

    public static void paintDesignatorSat(PixelCanvas c, @Nullable BlockPos designator) {
        PpiText.begin(c);
        int contentW = Math.max(8, (int) (c.size * PpiModeButtons.STRIP_U0));
        c.fill(0, 0, contentW, c.size, 0xFF040810);

        Vec3 focus = resolveFocus(designator);
        if (focus != null) {
            DesignatorFeedCapture.requestWall(focus);
        }

        int cx = contentW / 2;
        int cy = c.size / 2;
        c.hLine(cx - 10, cx + 10, cy, 0xAAFFFFFF);
        c.vLine(cx, cy - 8, cy + 8, 0xAAFFFFFF);

        PpiText.draw(c, "SAT DATA", 8, cy - 20, 0xFF66CCFF);
        PpiText.drawTiny(c, "VLS · Y+" + DesignatorFeedCapture.cameraAltitude(), 4, 4, 0xFFFFEE88);
        if (focus != null) {
            PpiText.drawTiny(c, String.format("X=%.0f", focus.x), 4, 12, 0xFF88CCAA);
            PpiText.drawTiny(c, String.format("Z=%.0f", focus.z), 4, 20, 0xFF88CCAA);
            PpiText.drawTiny(c, String.format("Y=%.0f", focus.y), 4, 28, 0xFF88CCAA);
        } else {
            PpiText.drawTiny(c, "NO DESIGNATOR", 8, cy + 4, 0xFF8899AA);
        }
        PpiText.drawTiny(c, "DATA", 4, c.size - 12, 0xFF3CFF9A);

        int border = 0xFF44CCFF;
        c.hLine(0, contentW - 1, 0, border);
        c.hLine(0, contentW - 1, c.size - 1, border);
        c.vLine(0, 0, c.size - 1, border);
        c.vLine(contentW - 1, 0, c.size - 1, border);
    }

    public static void paintMissileChase(PixelCanvas c) {
        PpiText.begin(c);
        int contentW = Math.max(8, (int) (c.size * PpiModeButtons.STRIP_U0));

        MissileChaseFeedCapture.requestWall();
        boolean track = MissileChaseFeedCapture.hasTrack();
        boolean live = track && MissileChaseFeedCapture.hasFrame()
                && OptClientSettings.quality() != OptClientSettings.Quality.OFF;

        if (live) {
            c.fill(0, 0, contentW, c.size, 0x00000000);
        } else {
            c.fill(0, 0, contentW, c.size, 0xFF040810);
        }

        int cx = contentW / 2;
        int cy = c.size / 2;
        c.hLine(cx - 14, cx + 14, cy, 0xAAFFAA88);
        c.vLine(cx, cy - 10, cy + 10, 0xAAFFAA88);

        PpiText.drawTiny(c, "MISSILE FEED", 4, 4, live ? 0xFFFFCCAA : 0xFFFFEE88);
        if (track) {
            String name = MissileChaseFeedCapture.trackName();
            if (name != null && !name.isEmpty()) {
                String clip = name.length() > 16 ? name.substring(0, 16) : name;
                PpiText.drawTiny(c, clip, 4, 12, 0xFF88CCAA);
            }
            double d = MissileChaseFeedCapture.trackDist();
            if (d >= 0) {
                PpiText.drawTiny(c, String.format("R %.0fm", d), 4, 20, 0xFFB8FFE0);
            }
            double alt = MissileChaseFeedCapture.trackAlt();
            if (!Double.isNaN(alt)) {
                PpiText.drawTiny(c, String.format("ALT %.0f", alt), 4, 28, 0xFFFFEE88);
            }
        } else {
            PpiText.draw(c, "NO MSL", 8, cy - 8, 0xFFFF8866);
            PpiText.drawTiny(c, MissileChaseFeedCapture.status(), 8, cy + 4, 0xFF8899AA);
        }
        PpiText.drawTiny(c, live ? "LIVE" : (track ? "WAIT" : "IDLE"), 4, c.size - 12,
                live ? 0xFF3CFF9A : 0xFFFFAA66);

        int border = live ? 0xFFFF8866 : 0xFF886644;
        c.hLine(0, contentW - 1, 0, border);
        c.hLine(0, contentW - 1, c.size - 1, border);
        c.vLine(0, 0, c.size - 1, border);
        c.vLine(contentW - 1, 0, c.size - 1, border);
    }

    @Nullable
    private static Vec3 resolveFocus(@Nullable BlockPos designator) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || designator == null) return null;
        var be = ExistingBlockEntities.get(mc.level, designator);
        if (be instanceof CoordinateDesignatorBlockEntity des) {
            Vec3 p = des.getDesignatedPos();
            if (p != null && p.lengthSqr() > 0) return p;
        }
        Object ship = VS2ReflectionHelper.getShipManagingPos(mc.level, designator);
        if (ship != null) {
            Vec3 w = VS2ReflectionHelper.shipyardPosToWorld(ship,
                    designator.getX() + 0.5, designator.getY() + 0.5, designator.getZ() + 0.5);
            if (w != null) return w;
        }
        return Vec3.atCenterOf(designator);
    }
}
