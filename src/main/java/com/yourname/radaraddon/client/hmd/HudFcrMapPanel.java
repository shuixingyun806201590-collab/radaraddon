package com.yourname.radaraddon.client.hmd;

import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.airborne.AirbornePgBoard;
import com.yourname.radaraddon.airborne.AirbornePgMission;
import com.yourname.radaraddon.airborne.AirborneSketchBoard;
import com.yourname.radaraddon.client.AirborneMissionClient;
import com.yourname.radaraddon.client.AirborneSketchClient;
import com.yourname.radaraddon.client.CrewBusClient;
import com.yourname.radaraddon.client.display.SensorFeedCache;
import com.yourname.radaraddon.client.screen.RadarWorkstationUi;
import com.yourname.radaraddon.client.worldmap.WorldMapApi;
import com.yourname.radaraddon.client.worldmap.WorldMapEngine;
import com.yourname.radaraddon.client.worldmap.WorldMapShips;
import com.yourname.radaraddon.client.worldmap.WorldMapView;
import com.yourname.radaraddon.firecontrol.BombReleaseOwnState;
import com.yourname.radaraddon.firecontrol.BombReleaseSolver;
import com.yourname.radaraddon.network.AirborneMissionActionPacket;
import com.yourname.radaraddon.network.EwActionPacket;
import com.yourname.radaraddon.network.AirborneSketchActionPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.SetGpsAimPacket;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import com.yourname.radaraddon.network.AirborneEsmPlotSnap;

/**
 * 机载 HUD 左侧半透明 GPS / 精确制导图，交互同右侧 B-scope（Alt 光标点选、滚轮缩放）。
 */
public final class HudFcrMapPanel {

    private static final int CORNER = 10;
    private static HudFcrMapLayout last;
    private static int dragCorner = -1;
    private static int dragAnchorX;
    private static int dragAnchorY;
    private static boolean panning;
    private static int panLastX;
    private static int panLastY;
    private static int panPx;
    private static int pressBtn;
    private static final WorldMapView VIEW = new WorldMapView();
    private static boolean centered;
    private static boolean followOwn = true;
    private static boolean pgMode;
    private static boolean canEdit;
    private static boolean inkMode;
    private static byte inkType = AirborneSketchBoard.LINE;
    private static byte inkColor = AirborneSketchBoard.RED;
    private static boolean sketching;
    private static float sketchX0, sketchZ0;
    private static int sketchSx, sketchSy;
    private static int sketchMx, sketchMy;

    private HudFcrMapPanel() {}

    public static HudFcrMapLayout lastLayout() {
        return last;
    }

    public static boolean isResizing() {
        return dragCorner >= 0;
    }

    public static boolean isPanning() {
        return panning || sketching;
    }

    public static boolean isSketching() {
        return sketching;
    }

    public static HudFcrMapLayout place(int sw, int sh, boolean showButtons) {
        HudFcrMapLayout L = new HudFcrMapLayout();
        HudLayoutPrefs.Data p = HudLayoutPrefs.get();
        int maxW = Math.max(HudLayoutPrefs.MIN_RADAR_W, Math.min(HudLayoutPrefs.MAX_RADAR_W, sw - 8));
        int maxH = Math.max(HudLayoutPrefs.MIN_RADAR_H, Math.min(HudLayoutPrefs.MAX_RADAR_H, sh - 8));
        int defW = Mth.clamp((int) (sw * 0.24f), 140, Math.min(200, maxW));
        int defH = Mth.clamp((int) (sh * 0.34f), 130, Math.min(180, maxH));
        L.w = p.wsoMapW > 0 ? Mth.clamp(p.wsoMapW, HudLayoutPrefs.MIN_RADAR_W, maxW) : defW;
        L.h = p.wsoMapH > 0 ? Mth.clamp(p.wsoMapH, HudLayoutPrefs.MIN_RADAR_H, maxH) : defH;
        if (p.wsoMapPlaced) {
            L.x = Mth.clamp(p.wsoMapX, 0, Math.max(0, sw - L.w));
            L.y = Mth.clamp(p.wsoMapY, 0, Math.max(0, sh - L.h));
        } else {
            L.x = 4;
            L.y = Math.max(8, sh - L.h - 8);
        }
        L.gx = L.x + 4;
        L.gy = L.y + 14;
        L.gw = Math.max(24, L.w - 8);
        int chrome = 18;
        if (showButtons) {
            chrome = (canEdit && inkMode) ? 48 : 32;
        }
        L.gh = Math.max(24, L.h - chrome);
        last = L;
        return L;
    }

    public static void render(GuiGraphics g, Font font, Minecraft mc, BlockPos fcrPos,
                              float alpha, boolean showButtons, boolean edit, int mx, int my) {
        if (mc == null || mc.player == null || fcrPos == null) return;
        canEdit = edit;
        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();
        HudFcrMapLayout L = place(sw, sh, showButtons);
        WorldMapEngine.INSTANCE.hudPanel = true;
        if (!centered) {
            VIEW.center(mc.player.getX(), mc.player.getZ());
            VIEW.pxPerBlock = 0.55;
            centered = true;
        } else if (followOwn && !panning && !sketching) {
            VIEW.center(mc.player.getX(), mc.player.getZ());
        }

        int bg = HmdSymbology.withAlpha(0xFF030806, Math.min(0.72f, alpha));
        g.fill(L.x, L.y, L.x + L.w, L.y + L.h, bg);
        int frame = HmdSymbology.withAlpha(HmdSymbology.PHOS, alpha * 0.9f);
        HmdSymbology.hLine(g, L.x, L.x + L.w - 1, L.y, frame);
        HmdSymbology.hLine(g, L.x, L.x + L.w - 1, L.y + L.h - 1, frame);
        HmdSymbology.vLine(g, L.x, L.y, L.y + L.h - 1, frame);
        HmdSymbology.vLine(g, L.x + L.w - 1, L.y, L.y + L.h - 1, frame);

        String title = pgMode ? "PG MAP" : "GPS MAP";
        if (!canEdit) title += "  VIEW";
        else if (inkMode) title += "  INK";
        HmdSymbology.text(g, font, title, L.x + 5, L.y + 3,
                HmdSymbology.withAlpha(pgMode ? HmdSymbology.AMBER : HmdSymbology.PHOS, alpha));

        WorldMapApi.paint(g, L.gx, L.gy, L.gw, L.gh, VIEW, mx, my);
        g.fill(L.gx, L.gy, L.gx + L.gw, L.gy + L.gh, 0x3305080C);

        g.enableScissor(L.gx, L.gy, L.gx + L.gw, L.gy + L.gh);
        drawOwn(g, mc, L);
        drawLooks(g, L, alpha);
        drawContacts(g, font, fcrPos, L);
        if (!pgMode) drawGps(g, font, L);
        else drawMission(g, font, mc, L);
        AirborneSketchClient.paint(g, VIEW, L.gx, L.gy, L.gw, L.gh, previewMark(), fcrPos);
        g.disableScissor();

        if (showButtons) {
            int by = (canEdit && inkMode) ? L.y + L.h - 30 : L.y + L.h - 16;
            int bx = L.x + 3;
            bx = addBtn(g, font, L, bx, by, 24, "GPS", "GPS", !pgMode, mx, my, alpha);
            bx = addBtn(g, font, L, bx, by, 20, "PG", "PG", pgMode, mx, my, alpha);
            bx = addBtn(g, font, L, bx, by, 22, "CTR", "CTR", followOwn, mx, my, alpha);
            if (canEdit) {
                bx = addBtn(g, font, L, bx, by, 22, "INK", "INK", inkMode, mx, my, alpha);
                if (!inkMode) {
                    bx = addBtn(g, font, L, bx, by, 22, "CLR", "CLR", false, mx, my, alpha);
                    addBtn(g, font, L, bx, by, 22, pgMode ? "GO" : "SET", "GO", false, mx, my, alpha);
                }
            }
            if (canEdit && inkMode) {
                int by2 = L.y + L.h - 16;
                int bx2 = L.x + 3;
                bx2 = addBtn(g, font, L, bx2, by2, 16, "LN", "LN", inkType == AirborneSketchBoard.LINE, mx, my, alpha);
                bx2 = addBtn(g, font, L, bx2, by2, 16, "AR", "AR", inkType == AirborneSketchBoard.ARROW, mx, my, alpha);
                bx2 = addBtn(g, font, L, bx2, by2, 14, "O", "O", inkType == AirborneSketchBoard.CIRCLE, mx, my, alpha);
                bx2 = addBtn(g, font, L, bx2, by2, 14, "X", "X", inkType == AirborneSketchBoard.CROSS, mx, my, alpha);
                bx2 = addBtn(g, font, L, bx2, by2, 12, "R", "RED", inkColor == AirborneSketchBoard.RED, mx, my, alpha);
                bx2 = addBtn(g, font, L, bx2, by2, 12, "G", "GRN", inkColor == AirborneSketchBoard.GREEN, mx, my, alpha);
                bx2 = addBtn(g, font, L, bx2, by2, 12, "B", "BLU", inkColor == AirborneSketchBoard.BLUE, mx, my, alpha);
                bx2 = addBtn(g, font, L, bx2, by2, 22, "UND", "UND", false, mx, my, alpha);
                addBtn(g, font, L, bx2, by2, 22, "WPE", "WPE", false, mx, my, alpha);
            }
        }
        if (showButtons || isResizing()
                || com.yourname.radaraddon.client.screen.HudScaleScreen.isOpen(mc)) {
            drawResizeGrips(g, L, mx, my, alpha);
        }
    }

    public static int hitCorner(int mx, int my) {
        HudFcrMapLayout L = last;
        if (L == null) return -1;
        if (inCorner(mx, my, L.x, L.y)) return 0;
        if (inCorner(mx, my, L.x + L.w - CORNER, L.y)) return 1;
        if (inCorner(mx, my, L.x, L.y + L.h - CORNER)) return 2;
        if (inCorner(mx, my, L.x + L.w - CORNER, L.y + L.h - CORNER)) return 3;
        return -1;
    }

    public static boolean beginResize(int mx, int my) {
        HudFcrMapLayout L = last;
        int c = hitCorner(mx, my);
        if (L == null || c < 0) return false;
        dragCorner = c;
        switch (c) {
            case 0 -> {
                dragAnchorX = L.x + L.w;
                dragAnchorY = L.y + L.h;
            }
            case 1 -> {
                dragAnchorX = L.x;
                dragAnchorY = L.y + L.h;
            }
            case 2 -> {
                dragAnchorX = L.x + L.w;
                dragAnchorY = L.y;
            }
            default -> {
                dragAnchorX = L.x;
                dragAnchorY = L.y;
            }
        }
        return true;
    }

    public static void dragResize(int mx, int my, int sw, int sh) {
        if (dragCorner < 0) return;
        int minW = HudLayoutPrefs.MIN_RADAR_W;
        int minH = HudLayoutPrefs.MIN_RADAR_H;
        int maxW = Math.max(minW, Math.min(HudLayoutPrefs.MAX_RADAR_W, sw - 4));
        int maxH = Math.max(minH, Math.min(HudLayoutPrefs.MAX_RADAR_H, sh - 4));
        int x;
        int y;
        int w;
        int h;
        switch (dragCorner) {
            case 0 -> {
                x = Mth.clamp(mx, Math.max(0, dragAnchorX - maxW), dragAnchorX - minW);
                y = Mth.clamp(my, Math.max(0, dragAnchorY - maxH), dragAnchorY - minH);
                w = dragAnchorX - x;
                h = dragAnchorY - y;
            }
            case 1 -> {
                y = Mth.clamp(my, Math.max(0, dragAnchorY - maxH), dragAnchorY - minH);
                x = dragAnchorX;
                w = Mth.clamp(mx - x, minW, Math.min(maxW, sw - x));
                h = dragAnchorY - y;
            }
            case 2 -> {
                x = Mth.clamp(mx, Math.max(0, dragAnchorX - maxW), dragAnchorX - minW);
                y = dragAnchorY;
                w = dragAnchorX - x;
                h = Mth.clamp(my - y, minH, Math.min(maxH, sh - y));
            }
            default -> {
                x = dragAnchorX;
                y = dragAnchorY;
                w = Mth.clamp(mx - x, minW, Math.min(maxW, sw - x));
                h = Mth.clamp(my - y, minH, Math.min(maxH, sh - y));
            }
        }
        x = Mth.clamp(x, 0, Math.max(0, sw - w));
        y = Mth.clamp(y, 0, Math.max(0, sh - h));
        HudLayoutPrefs.applyWsoMapBox(x, y, w, h);
    }

    public static void endResize() {
        if (dragCorner < 0) return;
        dragCorner = -1;
        HudLayoutPrefs.save();
    }

    public static boolean contains(int mx, int my) {
        HudFcrMapLayout L = last;
        return L != null && mx >= L.x && mx < L.x + L.w && my >= L.y && my < L.y + L.h;
    }

    public static boolean beginPan(int mx, int my, int button) {
        HudFcrMapLayout L = last;
        if (L == null || !inGrid(L, mx, my)) return false;
        if (canEdit && inkMode && button == 0) {
            return beginSketch(mx, my);
        }
        panning = true;
        panLastX = mx;
        panLastY = my;
        panPx = 0;
        pressBtn = button;
        return true;
    }

    public static void dragPan(int mx, int my) {
        if (sketching) {
            sketchMx = mx;
            sketchMy = my;
            return;
        }
        if (!panning) return;
        int dx = mx - panLastX;
        int dy = my - panLastY;
        if (dx == 0 && dy == 0) return;
        VIEW.panPixels(dx, dy);
        panPx += Math.abs(dx) + Math.abs(dy);
        panLastX = mx;
        panLastY = my;
        followOwn = false;
    }

    public static boolean endPan(Minecraft mc, BlockPos fcrPos, int mx, int my) {
        if (sketching) {
            return endSketch(fcrPos, mx, my);
        }
        boolean was = panning;
        int moved = panPx;
        int btn = pressBtn;
        panning = false;
        panPx = 0;
        if (!was || fcrPos == null) return was;
        if (moved >= 8) return true;
        if (!canEdit) return true;
        return clickMap(mc, fcrPos, mx, my, btn);
    }

    public static boolean click(Minecraft mc, BlockPos fcrPos, int mx, int my, int button) {
        HudFcrMapLayout L = last;
        if (L == null || fcrPos == null) return false;
        if (hitCorner(mx, my) >= 0) return true;
        for (int i = L.hits.size() - 1; i >= 0; i--) {
            HudFcrMapHit h = L.hits.get(i);
            if (!h.contains(mx, my)) continue;
            switch (h.id()) {
                case "GPS" -> pgMode = false;
                case "PG" -> pgMode = true;
                case "CTR" -> {
                    followOwn = true;
                    if (mc.player != null) VIEW.center(mc.player.getX(), mc.player.getZ());
                }
                case "INK" -> {
                    if (canEdit) inkMode = !inkMode;
                }
                case "LN" -> inkType = AirborneSketchBoard.LINE;
                case "AR" -> inkType = AirborneSketchBoard.ARROW;
                case "O" -> inkType = AirborneSketchBoard.CIRCLE;
                case "X" -> inkType = AirborneSketchBoard.CROSS;
                case "RED" -> inkColor = AirborneSketchBoard.RED;
                case "GRN" -> inkColor = AirborneSketchBoard.GREEN;
                case "BLU" -> inkColor = AirborneSketchBoard.BLUE;
                case "UND" -> {
                    if (canEdit) {
                        RadarAddonNetwork.INSTANCE.sendToServer(AirborneSketchActionPacket.undo(fcrPos));
                    }
                }
                case "WPE" -> {
                    if (canEdit) {
                        RadarAddonNetwork.INSTANCE.sendToServer(AirborneSketchActionPacket.clear(fcrPos));
                    }
                }
                case "CLR" -> {
                    if (!canEdit) break;
                    if (pgMode) {
                        RadarAddonNetwork.INSTANCE.sendToServer(
                                AirborneMissionActionPacket.op(fcrPos, AirbornePgBoard.UNDO_LEG,
                                        AirborneMissionClient.selectedId));
                    } else {
                        RadarAddonNetwork.INSTANCE.sendToServer(SetGpsAimPacket.clear(fcrPos));
                    }
                }
                case "GO" -> {
                    if (!canEdit) break;
                    if (pgMode) {
                        RadarAddonNetwork.INSTANCE.sendToServer(
                                AirborneMissionActionPacket.op(fcrPos, AirbornePgBoard.START,
                                        AirborneMissionClient.selectedId));
                    }
                }
                default -> {
                }
            }
            return true;
        }
        if (inGrid(L, mx, my)) {
            return beginPan(mx, my, button);
        }
        return mx >= L.x && mx < L.x + L.w && my >= L.y && my < L.y + L.h;
    }

    public static boolean zoom(int mx, int my, double delta) {
        HudFcrMapLayout L = last;
        if (L == null || !contains(mx, my)) return false;
        VIEW.zoomAt(mx, my, L.gx, L.gy, L.gw, L.gh, delta > 0 ? 1.25 : 0.8);
        followOwn = false;
        return true;
    }

    public static void releaseMapEngine(boolean hudStillOn, boolean worldMapOpen) {
        if (!hudStillOn) {
            WorldMapEngine.INSTANCE.hudPanel = false;
        }
        if (!hudStillOn && !worldMapOpen) {
            WorldMapEngine.INSTANCE.mapOpen = false;
        }
    }

    private static boolean clickMap(Minecraft mc, BlockPos fcrPos, int mx, int my, int button) {
        HudFcrMapLayout L = last;
        if (L == null || !inGrid(L, mx, my) || !canEdit) return false;
        if (pgMode) {
            byte mid = AirborneMissionClient.selectedId;
            BlockPos bind = AirborneMissionClient.bindRack;
            if (button == 0) {
                long shipId = WorldMapShips.pick(VIEW, L.gx, L.gy, L.gw, L.gh, mx, my);
                if (shipId == 0L) shipId = pickContact(fcrPos, mx, my, L);
                if (shipId != 0L) {
                    RadarAddonNetwork.INSTANCE.sendToServer(
                            AirborneMissionActionPacket.ship(fcrPos, mid, bind, shipId));
                    RadarAddonNetwork.INSTANCE.sendToServer(SetGpsAimPacket.ship(fcrPos, shipId));
                    toast(mc, "§a进表 VS #" + shipId);
                    return true;
                }
                Vec3 hit = VIEW.screenToWorld(mx, my, L.gx, L.gy, L.gw, L.gh);
                if (hit != null) {
                    RadarAddonNetwork.INSTANCE.sendToServer(
                            AirborneMissionActionPacket.point(fcrPos, mid, bind, hit));
                    RadarAddonNetwork.INSTANCE.sendToServer(SetGpsAimPacket.point(fcrPos, hit));
                    toast(mc, String.format("§a标记  %.0f  %.0f", hit.x, hit.z));
                }
                return true;
            }
            var plot = pickEsm(fcrPos, mx, my, L);
            if (plot != null) {
                Vec3 hit = new Vec3(plot.x(), plot.y(), plot.z());
                RadarAddonNetwork.INSTANCE.sendToServer(
                        AirborneMissionActionPacket.emitter(fcrPos, mid, bind, hit, plot.shipId()));
                toast(mc, "§aARM 标定雷达中心");
                return true;
            }
            Vec3 hit = VIEW.screenToWorld(mx, my, L.gx, L.gy, L.gw, L.gh);
            if (hit != null) {
                RadarAddonNetwork.INSTANCE.sendToServer(
                        AirborneMissionActionPacket.point(fcrPos, mid, bind, hit));
                RadarAddonNetwork.INSTANCE.sendToServer(SetGpsAimPacket.point(fcrPos, hit));
                toast(mc, String.format("§a标记  %.0f  %.0f", hit.x, hit.z));
            }
            return true;
        }
        boolean alt = mc != null && (org.lwjgl.glfw.GLFW.glfwGetKey(
                mc.getWindow().getWindow(), org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT_ALT) == org.lwjgl.glfw.GLFW.GLFW_PRESS
                || org.lwjgl.glfw.GLFW.glfwGetKey(
                mc.getWindow().getWindow(), org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT_ALT) == org.lwjgl.glfw.GLFW.GLFW_PRESS);
        SensorFeedCache.AirborneFeed ewFeed = feedOf(fcrPos);
        if (alt && ewFeed != null && ewFeed.ew != null && ewFeed.ew.hasEw) {
            var plot = pickEsm(fcrPos, mx, my, L);
            if (plot != null) {
                RadarAddonNetwork.INSTANCE.sendToServer(
                        EwActionPacket.designate(fcrPos, plot.x(), plot.y(), plot.z(), plot.shipId()));
                toast(mc, "§eEA 指定辐射源");
                return true;
            }
        }
        long shipId = WorldMapShips.pick(VIEW, L.gx, L.gy, L.gw, L.gh, mx, my);
        if (shipId != 0L) {
            RadarAddonNetwork.INSTANCE.sendToServer(SetGpsAimPacket.ship(fcrPos, shipId));
            toast(mc, "§aGPS  lock ship  " + shipId);
            return true;
        }
        Vec3 hit = VIEW.screenToWorld(mx, my, L.gx, L.gy, L.gw, L.gh);
        if (hit != null) {
            RadarAddonNetwork.INSTANCE.sendToServer(SetGpsAimPacket.point(fcrPos, hit));
            toast(mc, String.format("§aGPS  %.0f  %.0f", hit.x, hit.z));
        }
        return true;
    }

    private static boolean beginSketch(int mx, int my) {
        HudFcrMapLayout L = last;
        if (L == null) return false;
        Vec3 a = VIEW.screenToWorld(mx, my, L.gx, L.gy, L.gw, L.gh);
        if (a == null) return false;
        sketching = true;
        sketchX0 = (float) a.x;
        sketchZ0 = (float) a.z;
        sketchSx = mx;
        sketchSy = my;
        sketchMx = mx;
        sketchMy = my;
        pressBtn = 0;
        return true;
    }

    private static boolean endSketch(BlockPos fcrPos, int mx, int my) {
        sketching = false;
        HudFcrMapLayout L = last;
        if (L == null || fcrPos == null || !canEdit) return true;
        Vec3 b = VIEW.screenToWorld(mx, my, L.gx, L.gy, L.gw, L.gh);
        if (b == null) return true;
        float x1 = (float) b.x;
        float z1 = (float) b.z;
        if (inkType == AirborneSketchBoard.CROSS) {
            x1 = sketchX0;
            z1 = sketchZ0;
        } else if (Math.hypot(mx - sketchSx, my - sketchSy) < 4) {
            return true;
        }
        RadarAddonNetwork.INSTANCE.sendToServer(AirborneSketchActionPacket.add(fcrPos,
                new AirborneSketchBoard.Mark(inkType, inkColor, sketchX0, sketchZ0, x1, z1)));
        return true;
    }

    @Nullable
    private static AirborneSketchBoard.Mark previewMark() {
        if (!sketching) return null;
        HudFcrMapLayout L = last;
        if (L == null) return null;
        Vec3 b = VIEW.screenToWorld(sketchMx, sketchMy, L.gx, L.gy, L.gw, L.gh);
        float x1 = b != null ? (float) b.x : sketchX0;
        float z1 = b != null ? (float) b.z : sketchZ0;
        if (inkType == AirborneSketchBoard.CROSS) {
            x1 = sketchX0;
            z1 = sketchZ0;
        }
        return new AirborneSketchBoard.Mark(inkType, inkColor, sketchX0, sketchZ0, x1, z1);
    }

    private static void drawOwn(GuiGraphics g, Minecraft mc, HudFcrMapLayout L) {
        Vec3 p = mc.player.position();
        int[] s = VIEW.worldToScreen(p.x, p.z, L.gx, L.gy, L.gw, L.gh);
        int col = RadarWorkstationUi.MIL_PHOS;
        g.fill(s[0] - 1, s[1] - 1, s[0] + 2, s[1] + 2, col);
        float yaw = mc.player.getYRot();
        double rad = Math.toRadians(yaw);
        int x2 = s[0] - (int) (Math.sin(rad) * 8);
        int y2 = s[1] + (int) (Math.cos(rad) * 8);
        HmdSymbology.line(g, s[0], s[1], x2, y2, col);
    }

    private static void drawLooks(GuiGraphics g, HudFcrMapLayout L, float alpha) {
        if (!CrewBusClient.fresh()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        int[] o = VIEW.worldToScreen(mc.player.getX(), mc.player.getZ(), L.gx, L.gy, L.gw, L.gh);
        if (CrewBusClient.radarLookValid) {
            tickLook(g, o, CrewBusClient.radarLookYaw, HmdSymbology.withAlpha(HmdSymbology.PHOS, alpha));
        }
        if (CrewBusClient.fcrLookValid) {
            int col = CrewBusClient.cueBoosted()
                    ? HmdSymbology.withAlpha(HmdSymbology.WHITE, alpha)
                    : HmdSymbology.withAlpha(HmdSymbology.AMBER, alpha);
            tickLook(g, o, CrewBusClient.fcrLookYaw, col);
        }
    }

    private static void tickLook(GuiGraphics g, int[] o, float yaw, int col) {
        double rad = Math.toRadians(yaw);
        int x2 = o[0] - (int) (Math.sin(rad) * 14);
        int y2 = o[1] + (int) (Math.cos(rad) * 14);
        HmdSymbology.dashedLine(g, o[0], o[1], x2, y2, col);
        g.fill(x2 - 1, y2 - 1, x2 + 2, y2 + 2, col);
    }

    private static void drawGps(GuiGraphics g, Font font, HudFcrMapLayout L) {
        if (!CrewBusClient.hasGps || CrewBusClient.gps == null || CrewBusClient.gps.lengthSqr() < 1) return;
        int[] s = VIEW.worldToScreen(CrewBusClient.gps.x, CrewBusClient.gps.z, L.gx, L.gy, L.gw, L.gh);
        Minecraft mc = Minecraft.getInstance();
        float ring = gpsRingMeters(mc, CrewBusClient.gps);
        int rPx = (int) Math.round(ring * VIEW.pxPerBlock);
        boolean in = ownHoriz(mc, CrewBusClient.gps) <= ring + 2f;
        int ringCol = in ? RadarWorkstationUi.MIL_PHOS : 0xAAFFFFFF;
        HmdSymbology.dashedCircle(g, s[0], s[1], Math.max(6, rPx), ringCol);
        int col = RadarWorkstationUi.MIL_AMBER;
        g.fill(s[0] - 1, s[1] - 5, s[0] + 2, s[1] + 6, col);
        g.fill(s[0] - 5, s[1] - 1, s[0] + 6, s[1] + 2, col);
        HmdSymbology.text(g, font, String.format("GPS  R %.0f", (double) ring), s[0] + 6, s[1] - 9, col);
    }

    private static void drawContacts(GuiGraphics g, Font font, BlockPos fcrPos, HudFcrMapLayout L) {
        SensorFeedCache.AirborneFeed feed = feedOf(fcrPos);
        if (feed == null || feed.targets == null) return;
        for (var t : feed.targets) {
            int[] s = VIEW.worldToScreen(t.pos().x, t.pos().z, L.gx, L.gy, L.gw, L.gh);
            if (s[0] < L.gx || s[1] < L.gy || s[0] > L.gx + L.gw || s[1] > L.gy + L.gh) continue;
            if (t.iffFriend()) {
                int col = HmdSymbology.withAlpha(HmdSymbology.FRIEND, 1f);
                HmdSymbology.drawDiamond(g, s[0], s[1], 5, col);
                g.fill(s[0] - 1, s[1] - 1, s[0] + 2, s[1] + 2, col);
                continue;
            }
            boolean lock = t.shipId() == feed.primaryLockedId;
            boolean wso = t.shipId() == CrewBusClient.wsoCue;
            int col = wso ? RadarWorkstationUi.MIL_AMBER
                    : (lock ? RadarWorkstationUi.MIL_PHOS : RadarWorkstationUi.MIL_TEXT);
            int half = lock || wso ? 3 : 2;
            g.fill(s[0] - half, s[1] - half, s[0] + half + 1, s[1] + half + 1, col);
            if (wso) HmdSymbology.text(g, font, "W", s[0] + 4, s[1] - 5, col);
        }
        if (feed.hasEsm && feed.esmPlots != null) {
            for (var p : feed.esmPlots) {
                int[] s = VIEW.worldToScreen(p.x(), p.z(), L.gx, L.gy, L.gw, L.gh);
                int col = RadarWorkstationUi.MIL_WARN;
                g.fill(s[0] - 2, s[1] - 2, s[0] + 3, s[1] + 3, col);
            }
        }
    }

    private static void drawMission(GuiGraphics g, Font font, Minecraft mc, HudFcrMapLayout L) {
        Vec3 own = mc.player != null ? mc.player.position() : Vec3.ZERO;
        int n = 0;
        for (AirbornePgMission m : AirborneMissionClient.missions) {
            for (AirbornePgMission.Leg l : m.legs) {
                n++;
                if (l.aim == null || l.aim.lengthSqr() < 1) continue;
                int[] s = VIEW.worldToScreen(l.aim.x, l.aim.z, L.gx, L.gy, L.gw, L.gh);
                int col = l.state == AirbornePgMission.LEG_AIR ? RadarWorkstationUi.MIL_AMBER
                        : (l.state == AirbornePgMission.LEG_HIT ? RadarWorkstationUi.MIL_MUTED : 0xAAFFFFFF);
                g.fill(s[0] - 1, s[1] - 5, s[0] + 2, s[1] + 6, col);
                g.fill(s[0] - 5, s[1] - 1, s[0] + 6, s[1] + 2, col);
                boolean agm = LaserPodRackScan.isAgmKind(l.kind) || LaserPodRackScan.isOpticalMitlKind(l.kind);
                boolean arm = LaserPodRackScan.isArmKind(l.kind);
                String lab = (arm ? "R" : (agm ? "A" : "J")) + n;
                HmdSymbology.text(g, font, lab, s[0] + 6, s[1] - 9, col);
                if (l.state != AirbornePgMission.LEG_HIT) {
                    float ring = l.ringR > 8f ? l.ringR : AirborneMissionClient.maxRange;
                    if (ring < 8f) ring = BombReleaseSolver.MIN_ALT * BombReleaseSolver.GPS_GLIDE_RATIO;
                    int rPx = (int) Math.round(ring * VIEW.pxPerBlock);
                    HmdSymbology.dashedCircle(g, s[0], s[1], Math.max(6, rPx),
                            l.inRing ? RadarWorkstationUi.MIL_PHOS : 0x88FFFFFF);
                    Vec3 from = l.state == AirbornePgMission.LEG_AIR && l.munPos != null && l.munPos.lengthSqr() > 1
                            ? l.munPos : own;
                    int[] a = VIEW.worldToScreen(from.x, from.z, L.gx, L.gy, L.gw, L.gh);
                    HmdSymbology.line(g, a[0], a[1], s[0], s[1], col);
                }
            }
        }
    }

    private static SensorFeedCache.AirborneFeed feedOf(BlockPos fcrPos) {
        SensorFeedCache.AirborneFeed feed = SensorFeedCache.getAirborne(fcrPos);
        if (feed != null) return feed;
        if (CrewBusClient.radarPos != null && CrewBusClient.radarPos.asLong() != 0L) {
            return SensorFeedCache.getAirborne(CrewBusClient.radarPos);
        }
        return null;
    }

    private static long pickContact(BlockPos fcrPos, int mx, int my, HudFcrMapLayout L) {
        SensorFeedCache.AirborneFeed feed = feedOf(fcrPos);
        if (feed == null || feed.targets == null) return 0L;
        long best = 0L;
        double bestD = 12 * 12;
        for (var t : feed.targets) {
            if (t.shipId() == 0L || t.iffFriend()) continue;
            int[] s = VIEW.worldToScreen(t.pos().x, t.pos().z, L.gx, L.gy, L.gw, L.gh);
            double d = (s[0] - mx) * (s[0] - mx) + (s[1] - my) * (s[1] - my);
            if (d < bestD) {
                bestD = d;
                best = t.shipId();
            }
        }
        return best;
    }

    @Nullable
    private static AirborneEsmPlotSnap pickEsm(
            BlockPos fcrPos, int mx, int my, HudFcrMapLayout L) {
        SensorFeedCache.AirborneFeed feed = feedOf(fcrPos);
        if (feed == null || !feed.hasEsm || feed.esmPlots == null) return null;
        AirborneEsmPlotSnap best = null;
        double bestD = 16 * 16;
        for (var p : feed.esmPlots) {
            int[] s = VIEW.worldToScreen(p.x(), p.z(), L.gx, L.gy, L.gw, L.gh);
            double d = (s[0] - mx) * (s[0] - mx) + (s[1] - my) * (s[1] - my);
            if (d < bestD) {
                bestD = d;
                best = p;
            }
        }
        return best;
    }

    private static float gpsRingMeters(Minecraft mc, Vec3 aim) {
        BombReleaseOwnState own = captureOwn(mc);
        float r = BombReleaseSolver.maxReleaseRange(own, aim);
        return r > 8f ? r : BombReleaseSolver.MIN_ALT * BombReleaseSolver.GPS_GLIDE_RATIO;
    }

    private static float ownHoriz(Minecraft mc, Vec3 aim) {
        if (mc == null || mc.player == null || aim == null) return Float.MAX_VALUE;
        return (float) Math.hypot(mc.player.getX() - aim.x, mc.player.getZ() - aim.z);
    }

    private static BombReleaseOwnState captureOwn(Minecraft mc) {
        Vec3 pos = mc.player != null ? mc.player.position() : Vec3.ZERO;
        Vec3 vel = mc.player != null ? mc.player.getDeltaMovement() : Vec3.ZERO;
        float hdg = mc.player != null ? mc.player.getYRot() : 0f;
        Object ship = mc.level != null && mc.player != null
                ? VS2ReflectionHelper.getShipManagingPos(mc.level, mc.player.blockPosition()) : null;
        return BombReleaseSolver.captureOwn(ship, pos, vel, hdg);
    }

    private static int addBtn(GuiGraphics g, Font font, HudFcrMapLayout L, int x, int y, int w, String lab,
                              String id, boolean on, int mx, int my, float alpha) {
        int x1 = x + w;
        int y1 = y + 13;
        boolean hover = mx >= x && mx < x1 && my >= y && my < y1;
        int fill = on ? 0xAA3CFF6A : (hover ? 0x663CFF6A : 0x44020810);
        g.fill(x, y, x1, y1, fill);
        int col = HmdSymbology.withAlpha(on ? 0xFF041208 : HmdSymbology.PHOS, alpha);
        HmdSymbology.text(g, font, lab, x + Math.max(1, (w - font.width(lab)) / 2), y + 3, col);
        L.hits.add(new HudFcrMapHit(id, x, y, x1, y1));
        return x1 + 2;
    }

    private static void drawResizeGrips(GuiGraphics g, HudFcrMapLayout L, int mx, int my, float alpha) {
        int hover = hitCorner(mx, my);
        int[][] pts = {
                {L.x, L.y},
                {L.x + L.w - CORNER, L.y},
                {L.x, L.y + L.h - CORNER},
                {L.x + L.w - CORNER, L.y + L.h - CORNER}
        };
        for (int i = 0; i < 4; i++) {
            boolean on = i == hover || i == dragCorner;
            int col = HmdSymbology.withAlpha(on ? HmdSymbology.WHITE : HmdSymbology.PHOS, alpha * (on ? 1f : 0.75f));
            int x0 = pts[i][0];
            int y0 = pts[i][1];
            g.fill(x0, y0, x0 + CORNER, y0 + CORNER, on ? 0xAA3CFF6A : 0x44020810);
            HmdSymbology.hLine(g, x0, x0 + CORNER - 1, y0, col);
            HmdSymbology.hLine(g, x0, x0 + CORNER - 1, y0 + CORNER - 1, col);
            HmdSymbology.vLine(g, x0, y0, y0 + CORNER - 1, col);
            HmdSymbology.vLine(g, x0 + CORNER - 1, y0, y0 + CORNER - 1, col);
        }
    }

    private static boolean inCorner(int mx, int my, int x, int y) {
        return mx >= x && mx < x + CORNER && my >= y && my < y + CORNER;
    }

    private static boolean inGrid(HudFcrMapLayout L, int mx, int my) {
        return mx >= L.gx && mx < L.gx + L.gw && my >= L.gy && my < L.gy + L.gh;
    }

    private static void toast(Minecraft mc, String s) {
        if (mc.player != null) {
            mc.player.displayClientMessage(net.minecraft.network.chat.Component.literal(s), true);
        }
    }
}
