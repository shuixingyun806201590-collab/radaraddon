package com.yourname.radaraddon.client;

import com.yourname.radaraddon.client.screen.RadarGuiTheme;
import com.yourname.radaraddon.network.DesignatorRtsLockPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.vs2.ShipScanResult;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * 坐标指示器 RTS HUD。
 * 用 {@link RenderGuiEvent.Post} 绘制（不依赖 HOTBAR；Pre 会取消 HOTBAR 导致 HUD 全灭）。
 */
@OnlyIn(Dist.CLIENT)
public class DesignatorRtsHudRenderer {

    private static final Minecraft mc = Minecraft.getInstance();

    public static boolean rtsModeActive = false;
    public static Vec3 cameraPos = Vec3.ZERO;
    public static float cameraYaw = 0;
    public static BlockPos designatorPos = null;

    public static final List<ShipScanResult> scanResults = new ArrayList<>();
    public static long designatedShipId = 0;
    public static Vec3 designatedPos = Vec3.ZERO;
    public static Vec3 radarWorldPos = Vec3.ZERO;
    public static boolean isManualTarget = false;

    public static int flashTicks = 0;

    private static final int C_ACCENT = RadarGuiTheme.C_ACCENT;
    private static final int C_GREEN = RadarGuiTheme.C_GREEN;
    private static final int C_WARN = RadarGuiTheme.C_WARN;
    private static final int C_MUTED = RadarGuiTheme.C_MUTED;
    private static final int C_TEXT = RadarGuiTheme.C_TEXT;

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (mc.player == null || mc.screen != null || !rtsModeActive) return;

        while (KeyBindings.HEADTRACK_LOCK.consumeClick()) {
            flashTicks = 40;
            if (designatorPos != null) {
                Vec3 eye = new Vec3(DesignatorRtsController.camX, DesignatorRtsController.camY, DesignatorRtsController.camZ);
                float p = DesignatorRtsController.camPitch * ((float) Math.PI / 180F);
                float y = -DesignatorRtsController.camYaw * ((float) Math.PI / 180F);
                float cp = (float) Math.cos(p);
                Vec3 look = new Vec3(Math.sin(y) * cp, -Math.sin(p), Math.cos(y) * cp);
                RadarAddonNetwork.sendToServer(new DesignatorRtsLockPacket(designatorPos, eye, look));
            }
        }
        if (flashTicks > 0) flashTicks--;
    }

    @SubscribeEvent
    public static void onRenderGui(RenderGuiEvent.Post event) {
        if (!rtsModeActive) return;
        if (mc.screen != null && !(mc.screen instanceof net.minecraft.client.gui.screens.ChatScreen)) return;

        GuiGraphics g = event.getGuiGraphics();
        int screenW = mc.getWindow().getGuiScaledWidth();
        int screenH = mc.getWindow().getGuiScaledHeight();

        drawTopBar(g, screenW);
        drawRadar(g);
        drawWorldTargetsStable(g, screenW, screenH);
        drawCenterCrosshair(g, screenW, screenH);
        drawBottomHint(g, screenW, screenH);
    }

    private static void drawRadar(GuiGraphics g) {
        int x = DesignatorRtsRadarLayout.RADAR_X;
        int y = DesignatorRtsRadarLayout.RADAR_Y;
        int size = DesignatorRtsRadarLayout.RADAR_SIZE;
        int center = DesignatorRtsRadarLayout.RADAR_CENTER;
        long t = System.currentTimeMillis();

        g.fill(x - 4, y - 16, x + size + 4, y + size + 4, 0xCC061018);
        RadarGuiTheme.drawBorder(g, x - 4, y - 16, size + 8, size + 20, 0x662A5068);
        g.fill(x - 3, y - 15, x + 40, y - 14, C_ACCENT);
        g.drawString(mc.font, "SCOPE", x, y - 13, C_ACCENT, false);
        g.drawString(mc.font, "500m", x + size - 28, y - 13, C_MUTED, false);

        RadarGuiTheme.drawScopeWellClean(g, x, y, size);

        int cx = x + center, cy = y + center;
        for (int r = 1; r <= 4; r++) {
            int rad = (center * r) / 4;
            RadarGuiTheme.drawCircle(g, cx, cy, rad, r == 4 ? 0x6600E8FF : 0x2800E8FF);
        }
        g.fill(cx, y + 3, cx + 1, y + size - 3, 0x2200E8FF);
        g.fill(x + 3, cy, x + size - 3, cy + 1, 0x2200E8FF);
        g.fill(cx - 2, cy - 2, cx + 3, cy + 3, C_ACCENT);
        g.drawString(mc.font, "N", cx - 3, y + 4, C_ACCENT, false);

        if (cameraPos == null) return;
        double camX = cameraPos.x, camZ = cameraPos.z;
        double camY = cameraPos.y;

        synchronized (scanResults) {
            for (ShipScanResult s : scanResults) {
                int[] p = DesignatorRtsRadarLayout.worldToRadar(s.center.x, s.center.z, camX, camZ);
                if (p == null) continue;

                boolean isLocked = (s.shipId == designatedShipId);
                int color = isLocked ? C_GREEN : C_WARN;
                int half = isLocked ? 4 : 3;
                RadarGuiTheme.drawDiamond(g, p[0], p[1], half, color);
                if (isLocked) {
                    RadarGuiTheme.drawCornerBox(g, p[0], p[1], 16, 5, 1, C_GREEN);
                    if ((t / 350) % 2 == 0) {
                        RadarGuiTheme.drawCircle(g, p[0], p[1], half + 5, 0x5500FF88);
                    }
                    double speed = Math.hypot(s.velocity.x, s.velocity.z);
                    String speedText = String.format("%.0fm/s", speed);
                    int tw = mc.font.width(speedText);
                    g.drawString(mc.font, speedText, p[0] - tw / 2, p[1] - half - 11, C_TEXT, false);
                }
            }
        }

        if (isManualTarget && designatedPos != null && designatedPos.lengthSqr() > 0) {
            int[] p = DesignatorRtsRadarLayout.worldToRadar(designatedPos.x, designatedPos.z, camX, camZ);
            if (p != null) {
                RadarGuiTheme.drawDiamond(g, p[0], p[1], 4, C_ACCENT);
                RadarGuiTheme.drawCornerBox(g, p[0], p[1], 18, 6, 1, C_ACCENT);
            }
        }

        if ((designatedShipId != 0 || isManualTarget) && designatedPos != null && designatedPos.lengthSqr() > 0) {
            int[] p = DesignatorRtsRadarLayout.worldToRadar(designatedPos.x, designatedPos.z, camX, camZ);
            if (p != null) {
                int lc = isManualTarget ? C_ACCENT : C_GREEN;
                RadarGuiTheme.drawDashedLine(g, cx, cy, p[0], p[1], lc, 4, 3);
            }
        }

        // 悬停坐标：鼠标在 SCOPE 上时显示 X/Z
        double guiScale = mc.getWindow().getGuiScale();
        int mx = (int) (mc.mouseHandler.xpos() / guiScale);
        int my = (int) (mc.mouseHandler.ypos() / guiScale);
        double hoverDist = Math.hypot(mx - cx, my - cy);
        if (hoverDist <= center) {
            Vec3 world = DesignatorRtsRadarLayout.radarToWorld(mx, my, camX, camZ, camY);
            if (world != null) {
                RadarGuiTheme.drawDashedLine(g, cx, cy, mx, my, 0x8800E8FF, 4, 3);
                RadarGuiTheme.drawDiamond(g, mx, my, 3, RadarGuiTheme.C_AMBER);
                String tip = String.format("X=%.0f  Z=%.0f", world.x, world.z);
                int tw = mc.font.width(tip);
                int tipX = Math.min(mx + 10, x + size - tw - 4);
                int tipY = Math.max(y + 4, my - 14);
                g.fill(tipX - 2, tipY - 2, tipX + tw + 4, tipY + 11, 0xEE061018);
                RadarGuiTheme.drawBorder(g, tipX - 2, tipY - 2, tw + 6, 13, 0x6600E8FF);
                g.drawString(mc.font, tip, tipX, tipY, RadarGuiTheme.C_AMBER, false);
            }
        }
    }

    private static void drawWorldTargetsStable(GuiGraphics g, int screenW, int screenH) {
        if (cameraPos == null) return;
        double camX = cameraPos.x;
        double camZ = cameraPos.z;
        double camY = Math.max(80.0, cameraPos.y);
        double halfWorld = camY * 0.85;
        int scx = screenW / 2;
        int scy = screenH / 2;
        long t = System.currentTimeMillis();

        synchronized (scanResults) {
            for (ShipScanResult s : scanResults) {
                boolean isLocked = (s.shipId == designatedShipId);
                double dx = s.center.x - camX;
                double dz = s.center.z - camZ;
                if (Math.hypot(dx, dz) > halfWorld * 1.2) continue;

                int guiX = scx + (int) ((dx / halfWorld) * (screenH * 0.45));
                int guiY = scy + (int) ((dz / halfWorld) * (screenH * 0.45));
                if (guiX < -40 || guiX > screenW + 40 || guiY < -40 || guiY > screenH + 40) continue;

                int boxColor = isLocked ? C_GREEN : RadarGuiTheme.C_AMBER;
                int boxSize = isLocked ? 28 : 18;
                RadarGuiTheme.drawCornerBox(g, guiX, guiY, boxSize, isLocked ? 10 : 7, 2, boxColor);
                if (isLocked && (t / 300) % 2 == 0) {
                    RadarGuiTheme.drawCircle(g, guiX, guiY, boxSize / 2 + 3, 0x4400FF88);
                }
                if (isLocked) {
                    String info = "#" + s.shipId;
                    int iw = mc.font.width(info);
                    g.fill(guiX - iw / 2 - 2, guiY - 16, guiX + iw / 2 + 2, guiY - 6, 0xAA061018);
                    g.drawString(mc.font, info, guiX - iw / 2, guiY - 14, C_GREEN, false);
                }
            }
        }
    }

    private static void drawCenterCrosshair(GuiGraphics g, int screenW, int screenH) {
        int cx = screenW / 2;
        int cy = screenH / 2;
        long t = System.currentTimeMillis();

        int color = (flashTicks > 0 && (flashTicks / 3) % 2 == 0) ? 0xFFFFFFFF : C_ACCENT;
        RadarGuiTheme.drawCornerBox(g, cx, cy, 52, 18, 2, color);
        g.fill(cx - 10, cy, cx + 11, cy + 1, color);
        g.fill(cx, cy - 10, cx + 1, cy + 11, color);

        if (flashTicks > 0) {
            RadarGuiTheme.drawPulseRings(g, cx, cy, 20, 0x00E8FF, t);
        }

        if (designatedShipId != 0) {
            String txt = "已装定  Ship #" + designatedShipId;
            int w = mc.font.width(txt);
            g.fill(cx - w / 2 - 4, cy - 48, cx + w / 2 + 4, cy - 36, 0xAA061018);
            g.drawString(mc.font, txt, cx - w / 2, cy - 46, C_GREEN, false);
        } else if (isManualTarget && designatedPos != null && designatedPos.lengthSqr() > 0) {
            String txt = String.format("手动  X=%.0f  Z=%.0f", designatedPos.x, designatedPos.z);
            int w = mc.font.width(txt);
            g.fill(cx - w / 2 - 4, cy - 48, cx + w / 2 + 4, cy - 36, 0xAA061018);
            g.drawString(mc.font, txt, cx - w / 2, cy - 46, C_ACCENT, false);
        }
    }

    private static void drawTopBar(GuiGraphics g, int screenW) {
        g.fill(0, 0, screenW, 26, 0xE0060C14);
        g.fill(0, 25, screenW, 26, 0x6600E8FF);
        g.fill(8, 4, 10, 22, C_ACCENT);
        g.drawString(mc.font, "垂发目标指示器  卫星俯视", 14, 9, C_ACCENT, false);

        if (cameraPos != null) {
            String info = String.format("高度 %.0f  |  WASD 移动  |  滚轮调高  |  ESC 退出", cameraPos.y);
            g.drawString(mc.font, info, 170, 9, C_MUTED, false);
        }

        String contacts = "接触 " + scanResults.size();
        int cw = mc.font.width(contacts);
        RadarGuiTheme.drawChip(g, mc.font, contacts, screenW - cw - 18, 7,
                scanResults.isEmpty() ? C_MUTED : C_GREEN);

        String lockChip = designatedShipId != 0 ? "TRACK" : (isManualTarget ? "MANUAL" : "IDLE");
        int lockColor = designatedShipId != 0 ? C_GREEN : (isManualTarget ? C_ACCENT : C_MUTED);
        int chipW = mc.font.width(lockChip) + 14;
        RadarGuiTheme.drawChip(g, mc.font, lockChip, screenW - cw - 24 - chipW, 7, lockColor);
    }

    private static void drawBottomHint(GuiGraphics g, int screenW, int screenH) {
        String hint = "F 锁定准星目标   ·   左键 SCOPE 装定   ·   右键清除";
        int tw = mc.font.width(hint);
        int x = (screenW - tw) / 2;
        int y = screenH - 18;
        g.fill(x - 6, y - 3, x + tw + 6, y + 11, 0x99061018);
        g.drawString(mc.font, hint, x, y, C_MUTED, false);
    }

    public static int[] toRadar(double wx, double wz) {
        if (cameraPos == null) return null;
        return DesignatorRtsRadarLayout.worldToRadar(wx, wz, cameraPos.x, cameraPos.z);
    }

    public static long findShipAtRadar(int mx, int my) {
        double bestDist = 12.0;
        long bestShip = 0;
        synchronized (scanResults) {
            for (ShipScanResult s : scanResults) {
                int[] p = toRadar(s.center.x, s.center.z);
                if (p == null) continue;
                double d = Math.hypot(mx - p[0], my - p[1]);
                if (d < bestDist) {
                    bestDist = d;
                    bestShip = s.shipId;
                }
            }
        }
        return bestShip;
    }

    public static void updateData(BlockPos pos, List<ShipScanResult> results,
                                  long shipId, Vec3 desPos, Vec3 radarPos, boolean manual) {
        designatorPos = pos;
        synchronized (scanResults) {
            scanResults.clear();
            if (results != null) scanResults.addAll(results);
        }
        designatedShipId = shipId;
        designatedPos = desPos != null ? desPos : Vec3.ZERO;
        radarWorldPos = radarPos != null ? radarPos : Vec3.ZERO;
        isManualTarget = manual;
    }

    public static void clearData() {
        designatorPos = null;
        synchronized (scanResults) { scanResults.clear(); }
        designatedShipId = 0;
        designatedPos = Vec3.ZERO;
        radarWorldPos = Vec3.ZERO;
        isManualTarget = false;
        flashTicks = 0;
    }
}
